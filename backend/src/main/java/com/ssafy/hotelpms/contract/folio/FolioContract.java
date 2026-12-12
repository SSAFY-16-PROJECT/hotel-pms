package com.ssafy.hotelpms.contract.folio;

import java.time.LocalDate;

public interface FolioContract {

    long openFolio(OpenFolioCommand command);

    void recordPrepaid(PaymentCommand command);

    void recordRefund(PaymentCommand command);

    void settleAndClose(SettleCommand command);

    record OpenFolioCommand(long reservationId, LocalDate businessDate, long actorId) {
    }

    record PaymentCommand(
            long reservationId,
            long amount,
            String method,
            LocalDate businessDate,
            long actorId) {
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
