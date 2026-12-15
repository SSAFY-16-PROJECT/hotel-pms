package com.ssafy.hotelpms.operations.guest.dto;

import java.time.LocalDate;

public record GuestReservationItem(
        long reservationId,
        String reservationNo,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        String roomTypeCode,
        String roomNo,
        String status,
        long totalAmount) {
}
