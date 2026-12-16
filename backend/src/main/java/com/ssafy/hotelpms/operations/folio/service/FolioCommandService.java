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
import com.ssafy.hotelpms.operations.folio.dto.FolioItemResult;
import com.ssafy.hotelpms.operations.folio.dto.PaymentRequest;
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
            recordAudit(user, folio, item);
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

    private FolioItemResult resultOf(FolioItem item, LoginUser user) {
        FolioLedger ledger = FolioLedger.of(
                folioItemRepository.findByFolioIdOrderByBusinessDateAscIdAsc(item.getFolioId()));
        return new FolioItemResult(FolioItemResponses.of(item, ledger, user.name()), ledger.balance());
    }

    private void recordAudit(LoginUser user, Folio folio, FolioItem item) {
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("folioId", folio.getId());
        after.put("reservationId", folio.getReservationId());
        after.put("itemType", item.getItemType());
        after.put("amount", item.getAmount());
        auditLogService.record(new AuditEntry(AuditActor.user(user.id()), AuditAction.CREATE, AUDIT_TARGET,
                item.getId(), null, after, item.getDescription()));
    }

    private LocalDate businessDate() {
        return hotelSettingService.get().currentBusinessDate();
    }
}
