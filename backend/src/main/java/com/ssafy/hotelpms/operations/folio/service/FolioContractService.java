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

@Service
@RequiredArgsConstructor
public class FolioContractService implements FolioContract {

    private final FolioRepository folioRepository;
    private final FolioItemRepository folioItemRepository;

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
