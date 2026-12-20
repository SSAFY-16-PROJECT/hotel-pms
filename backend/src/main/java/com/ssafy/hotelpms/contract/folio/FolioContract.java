package com.ssafy.hotelpms.contract.folio;

import java.time.LocalDate;
import java.util.Optional;

public interface FolioContract {

    long openFolio(OpenFolioCommand command);

    void recordPrepaid(PaymentCommand command);

    void recordRefund(PaymentCommand command);

    void recordPenalty(PenaltyCommand command);

    void settleAndClose(SettleCommand command);

    Optional<FolioSummary> findFolioSummary(long reservationId);

    record OpenFolioCommand(long reservationId, LocalDate businessDate, long actorId) {
    }

    record PaymentCommand(
            long reservationId,
            long amount,
            String method,
            LocalDate businessDate,
            long actorId) {
    }

    record PenaltyCommand(
            long reservationId,
            String penaltyCode,
            long amount,
            LocalDate businessDate,
            long actorId) {
    }

    record FolioSummary(
            String status,
            long prepaidAmount,
            String prepaidMethod,
            Long preauthAmount,
            long balance) {
    }

    record SettleCommand(
            long reservationId,
            String penaltyCode,
            long penaltyAmount,
            long refundAmount,
            String refundMethod,
            LocalDate businessDate,
            long actorId) {
    }
}
