package com.ssafy.hotelpms.contract.reservation;

import java.time.LocalDate;

public record ReservationSummary(
        long reservationId,
        String reservationNo,
        String status,
        long guestId,
        long bookedRoomTypeId,
        long roomTypeId,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        int version) {
}
