package com.ssafy.hotelpms.contract.reservation;

import java.time.LocalDate;

public interface ReservationStatusContract {

    ReservationSummary checkIn(CheckInCommand command);

    ReservationSummary checkOut(CheckOutCommand command);

    NoShowResult markNoShow(NoShowCommand command);

    record CheckInCommand(
            long reservationId,
            LocalDate businessDate,
            long actorId,
            Integer expectedVersion,
            Long actualGuestId) {
    }

    record CheckOutCommand(
            long reservationId,
            LocalDate businessDate,
            long actorId,
            Integer expectedVersion) {
    }

    record NoShowCommand(long reservationId, LocalDate businessDate, long actorId) {
    }

    record NoShowResult(ReservationSummary reservation, long penaltyAmount, long refundAmount) {
    }
}
