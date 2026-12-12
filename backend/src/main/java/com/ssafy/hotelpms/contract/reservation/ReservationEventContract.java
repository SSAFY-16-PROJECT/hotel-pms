package com.ssafy.hotelpms.contract.reservation;

import java.time.LocalDate;

public interface ReservationEventContract {

    void handle(ReservationEvent event);

    enum EventType {
        CONFIRMED,
        DATES_CHANGED,
        CANCELLED,
        NO_SHOW
    }

    record ReservationEvent(
            EventType type,
            long reservationId,
            long roomTypeId,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            LocalDate businessDate,
            long actorId) {
    }
}
