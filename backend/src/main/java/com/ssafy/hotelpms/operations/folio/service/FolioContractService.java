package com.ssafy.hotelpms.operations.folio.service;

import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.folio.FolioContract;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.folio.domain.Folio;
import com.ssafy.hotelpms.operations.folio.domain.FolioItem;
import com.ssafy.hotelpms.operations.folio.domain.FolioItemCode;
import com.ssafy.hotelpms.operations.folio.domain.FolioLedger;
import com.ssafy.hotelpms.operations.folio.domain.PaymentMethod;
import com.ssafy.hotelpms.operations.folio.repository.FolioItemRepository;
import com.ssafy.hotelpms.operations.folio.repository.FolioRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 계약 ⑪ 구현: 금액 계산은 판매 영역, 일 마감 중에도 잠금 대기(D-51)
@Service
@RequiredArgsConstructor
public class FolioContractService implements FolioContract {

    private final FolioRepository folioRepository;
    private final FolioItemRepository folioItemRepository;

    // 예약당 1개: 이미 있으면 기존 id
    @Override
    @Transactional
    public long openFolio(OpenFolioCommand command) {
        return folioRepository.findByReservationId(command.reservationId())
                .orElseGet(() -> folioRepository.save(Folio.open(command.reservationId())))
                .getId();
    }

    @Override
    @Transactional
    public void recordPrepaid(PaymentCommand command) {
        Folio folio = lockOpenFolio(command.reservationId());
        folioItemRepository.save(FolioItem.prepaid(folio.getId(), command.amount(),
                PaymentMethod.valueOf(command.method()), command.businessDate(), command.actorId()));
    }

    // 도착 전 변경의 차액 환불
    @Override
    @Transactional
    public void recordRefund(PaymentCommand command) {
        Folio folio = lockOpenFolio(command.reservationId());
        List<FolioItem> items = folioItemRepository.findByFolioIdOrderByBusinessDateAscIdAsc(folio.getId());
        folioItemRepository.save(refundOf(folio, FolioLedger.of(items), command.amount(), command.method(),
                command.businessDate(), command.actorId()));
    }

    @Override
    @Transactional
    public void recordPenalty(PenaltyCommand command) {
        Folio folio = lockOpenFolio(command.reservationId());
        folioItemRepository.save(FolioItem.penalty(folio.getId(), FolioItemCode.valueOf(command.penaltyCode()),
                command.amount(), command.businessDate(), command.actorId()));
    }

    // 취소·노쇼 정산: 위약금·환불 기록, 잔액 0 확인 후 닫기
    @Override
    @Transactional
    public void settleAndClose(SettleCommand command) {
        Folio folio = lockOpenFolio(command.reservationId());
        List<FolioItem> items = new ArrayList<>(
                folioItemRepository.findByFolioIdOrderByBusinessDateAscIdAsc(folio.getId()));

        if (command.penaltyAmount() > 0) {
            items.add(folioItemRepository.save(FolioItem.penalty(folio.getId(),
                    FolioItemCode.valueOf(command.penaltyCode()), command.penaltyAmount(),
                    command.businessDate(), command.actorId())));
        }
        if (command.refundAmount() > 0) {
            items.add(folioItemRepository.save(refundOf(folio, FolioLedger.of(items), command.refundAmount(),
                    command.refundMethod(), command.businessDate(), command.actorId())));
        }

        // 잔액 불일치: 판매 쪽 계산 오류, 예약 처리 전체 롤백
        long balance = FolioLedger.of(items).balance();
        if (balance != 0) {
            throw new IllegalStateException(
                    "정산 뒤 잔액이 0이 아닙니다: reservationId=%d, balance=%d"
                            .formatted(command.reservationId(), balance));
        }
        folio.close();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<FolioSummary> findFolioSummary(long reservationId) {
        return folioRepository.findByReservationId(reservationId).map(folio -> {
            FolioLedger ledger = FolioLedger.of(
                    folioItemRepository.findByFolioIdOrderByBusinessDateAscIdAsc(folio.getId()));
            return new FolioSummary(folio.getStatus().name(), ledger.prepaidTotal(),
                    ledger.firstPrepaidMethod().map(PaymentMethod::name).orElse(null), folio.getPreauthAmount(),
                    ledger.balance());
        });
    }

    // 폴리오 없음: openFolio 미호출(판매 쪽 오류)
    private Folio lockOpenFolio(long reservationId) {
        Folio folio = folioRepository.findByReservationIdForUpdate(reservationId)
                .orElseThrow(() -> new IllegalStateException("폴리오가 없습니다: reservationId=" + reservationId));
        if (!folio.isOpen()) {
            throw new CustomException(OperationsErrorCode.FOLIO_CLOSED);
        }
        return folio;
    }

    private static FolioItem refundOf(Folio folio, FolioLedger ledger, long amount, String method,
            LocalDate businessDate, long actorId) {
        Long refItemId = ledger.firstRefundablePayment(amount)
                .map(FolioItem::getId)
                .orElse(null);
        return FolioItem.refund(folio.getId(), amount, PaymentMethod.valueOf(method), refItemId, null,
                businessDate, actorId);
    }
}
