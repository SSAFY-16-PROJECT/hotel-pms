package com.ssafy.hotelpms.operations.folio.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.folio.domain.Folio;
import com.ssafy.hotelpms.operations.folio.domain.FolioItem;
import com.ssafy.hotelpms.operations.folio.domain.FolioItemType;
import com.ssafy.hotelpms.operations.folio.domain.FolioLedger;
import com.ssafy.hotelpms.operations.folio.dto.AddFolioItemRequest;
import com.ssafy.hotelpms.operations.folio.dto.AdjustmentRequest;
import com.ssafy.hotelpms.operations.folio.dto.FolioItemResult;
import com.ssafy.hotelpms.operations.folio.dto.PaymentRequest;
import com.ssafy.hotelpms.operations.folio.dto.RefundRequest;
import com.ssafy.hotelpms.operations.folio.repository.FolioItemRepository;
import com.ssafy.hotelpms.operations.folio.repository.FolioRepository;
import com.ssafy.hotelpms.operations.nightaudit.service.NightAuditGuard;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 직원 폴리오 입력(OP-16~19): 일 마감 확인 → 폴리오 잠금 → OPEN 확인 → 기록
@Service
@RequiredArgsConstructor
public class FolioCommandService {

    private static final String AUDIT_TARGET = "FOLIO_ITEM";
    private static final String AUDIT_TARGET_RESERVATION = "RESERVATION";
    private static final String IN_HOUSE = "IN_HOUSE";

    private final FolioRepository folioRepository;
    private final FolioItemRepository folioItemRepository;
    private final ReservationQueryContract reservationQueryContract;
    private final HotelSettingService hotelSettingService;
    private final NightAuditGuard nightAuditGuard;
    private final AuditLogService auditLogService;

    @Transactional
    public FolioItemResult addItem(LoginUser user, long folioId, AddFolioItemRequest request) {
        String description = FolioInputs.blankToNull(request.description());
        checkItemInput(request, description);
        nightAuditGuard.checkNotRunning();
        Folio folio = lockOpenFolio(folioId);
        requireInHouse(folio);

        LocalDate businessDate = businessDate();
        FolioItem item = folioItemRepository.save(request.itemType() == FolioItemType.INCIDENTAL
                ? FolioItem.incidental(folioId, request.code(), request.amount(), description, businessDate,
                        user.id())
                : FolioItem.compensation(folioId, request.amount(), description, businessDate, user.id()));
        // 감사 로그: 보상·할인 판단만(BR-14). 부대 매출은 원장이 기록
        if (item.getItemType() == FolioItemType.ADJUSTMENT) {
            recordAudit(user, AuditAction.CREATE, AUDIT_TARGET, item.getId(), folio, item, item.getDescription());
        }
        return resultOf(item, user);
    }

    // 받을 금액보다 많아도 저장, 차액은 환불로 처리(OP-17)
    @Transactional
    public FolioItemResult recordPayment(LoginUser user, long folioId, PaymentRequest request) {
        nightAuditGuard.checkNotRunning();
        Folio folio = lockOpenFolio(folioId);
        requireInHouse(folio);

        FolioItem item = folioItemRepository.save(FolioItem.payment(folioId, request.amount(), request.method(),
                FolioInputs.blankToNull(request.description()), businessDate(), user.id()));
        return resultOf(item, user);
    }

    // 초과 결제 반환만: 환불 뒤 잔액 0 이하(FR-B7-04). 취소·노쇼·조기 퇴실 환불은 각 처리가 기록
    @Transactional
    public FolioItemResult recordRefund(LoginUser user, long folioId, RefundRequest request) {
        nightAuditGuard.checkNotRunning();
        Folio folio = lockOpenFolio(folioId);
        FolioLedger ledger = ledgerOf(folioId);

        FolioItem payment = ledger.find(request.refItemId())
                .filter(item -> item.isPayment() && !ledger.isAdjusted(item.getId()))
                .orElseThrow(() -> new CustomException(OperationsErrorCode.NOT_REFUNDABLE_ITEM));
        long maxAmount = Math.min(Math.max(-ledger.balance(), 0), ledger.refundable(payment));
        if (request.amount() > maxAmount) {
            throw new CustomException(OperationsErrorCode.REFUND_LIMIT_EXCEEDED,
                    "환불할 수 있는 금액은 최대 %,d원입니다.".formatted(maxAmount), Map.of("maxAmount", maxAmount));
        }

        String reason = request.reason().strip();
        FolioItem refund = folioItemRepository.save(FolioItem.refund(folioId, request.amount(), request.method(),
                payment.getId(), reason, businessDate(), user.id()));
        recordAudit(user, AuditAction.CREATE, AUDIT_TARGET, refund.getId(), folio, refund, reason);
        return resultOf(refund, user);
    }

    // 잘못 넣은 항목 되돌리기: 반대 부호 전액(D-46)
    @Transactional
    public FolioItemResult adjust(LoginUser user, long folioId, AdjustmentRequest request) {
        nightAuditGuard.checkNotRunning();
        Folio folio = lockOpenFolio(folioId);
        FolioItem original = folioItemRepository.findById(request.refItemId())
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (original.getFolioId() != folioId) {
            throw new CustomException(OperationsErrorCode.NOT_ADJUSTABLE_ITEM);
        }
        // 폴리오 잠금 뒤 확인: 같은 항목 동시 조정은 하나만 성공
        FolioLedger ledger = ledgerOf(folioId);
        if (ledger.isAdjusted(original.getId())) {
            throw new CustomException(OperationsErrorCode.ALREADY_ADJUSTED);
        }
        if (!ledger.isAdjustable(original)) {
            throw new CustomException(OperationsErrorCode.NOT_ADJUSTABLE_ITEM);
        }

        String reason = request.reason().strip();
        FolioItem reversal = folioItemRepository.save(
                FolioItem.reversal(folioId, original, reason, businessDate(), user.id()));
        // 위약금 되돌리기: 나중 면제로 기록(FR-B4-06, D-46)
        if (original.getItemType() == FolioItemType.FEE) {
            recordAudit(user, AuditAction.WAIVE_PENALTY, AUDIT_TARGET_RESERVATION, folio.getReservationId(), folio,
                    reversal, reason);
        } else {
            recordAudit(user, AuditAction.CREATE, AUDIT_TARGET, reversal.getId(), folio, reversal, reason);
        }
        return resultOf(reversal, user);
    }

    private static void checkItemInput(AddFolioItemRequest request, String description) {
        switch (request.itemType()) {
            case INCIDENTAL -> {
                if (request.code() == null || request.code().getItemType() != FolioItemType.INCIDENTAL) {
                    throw FolioInputs.invalidField("code", "항목 코드를 선택하십시오");
                }
            }
            case ADJUSTMENT -> {
                if (description == null) {
                    throw FolioInputs.invalidField("description", "보상·할인 사유를 입력하십시오");
                }
            }
            default -> throw FolioInputs.invalidField("itemType", "부대 매출이나 보상·할인만 추가할 수 있습니다");
        }
    }

    // 폴리오 행 잠금 후 OPEN 확인: 체크아웃·취소와 겹쳐도 닫힌 폴리오에 기록 불가(FR-B7-07)
    private Folio lockOpenFolio(long folioId) {
        Folio folio = folioRepository.findByIdForUpdate(folioId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (!folio.isOpen()) {
            throw new CustomException(OperationsErrorCode.FOLIO_CLOSED);
        }
        return folio;
    }

    // 예약 상태는 계약 ⑭로 확인(BR-05)
    private void requireInHouse(Folio folio) {
        ReservationView reservation = reservationQueryContract.findReservations(List.of(folio.getReservationId()))
                .stream()
                .findFirst()
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (!IN_HOUSE.equals(reservation.status())) {
            throw new CustomException(OperationsErrorCode.FOLIO_NOT_IN_HOUSE);
        }
    }

    private FolioLedger ledgerOf(long folioId) {
        return FolioLedger.of(folioItemRepository.findByFolioIdOrderByBusinessDateAscIdAsc(folioId));
    }

    private FolioItemResult resultOf(FolioItem item, LoginUser user) {
        FolioLedger ledger = ledgerOf(item.getFolioId());
        return new FolioItemResult(FolioItemResponses.of(item, ledger, user.name()), ledger.balance());
    }

    // 감사 로그: 넣은 항목 요약, 사유는 입력한 사유(BR-14)
    private void recordAudit(LoginUser user, AuditAction action, String targetType, long targetId, Folio folio,
            FolioItem item, String reason) {
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("folioId", folio.getId());
        after.put("reservationId", folio.getReservationId());
        after.put("itemId", item.getId());
        after.put("itemType", item.getItemType());
        after.put("amount", item.getAmount());
        after.put("refItemId", item.getRefItemId());
        auditLogService.record(new AuditEntry(AuditActor.user(user.id()), action, targetType, targetId, null, after,
                reason));
    }

    private LocalDate businessDate() {
        return hotelSettingService.get().currentBusinessDate();
    }
}
