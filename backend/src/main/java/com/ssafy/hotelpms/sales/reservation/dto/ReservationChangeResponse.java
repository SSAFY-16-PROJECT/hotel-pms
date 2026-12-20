package com.ssafy.hotelpms.sales.reservation.dto;

import com.ssafy.hotelpms.sales.reservation.domain.Reservation;
import java.time.LocalDate;

public record ReservationChangeResponse(
        long id,
        String reservationNo,
        String status,
        long roomTypeId,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        long totalAmount,
        int version,
        long additionalPrepaidAmount,
        long penaltyAmount,
        long refundAmount,
        String refundMethod,
        String assignmentEffect) {

    public static ReservationChangeResponse of(Reservation reservation, ChangeQuoteResponse quote) {
        return new ReservationChangeResponse(reservation.getId(), reservation.getReservationNo(),
                reservation.getStatus().name(), reservation.getRoomTypeId(), reservation.getCheckInDate(),
                reservation.getCheckOutDate(), reservation.getTotalAmount(), reservation.getVersion(),
                quote.additionalPrepaidAmount(), quote.penaltyAmount(), quote.refundAmount(), quote.refundMethod(),
                quote.assignment() == null ? null : quote.assignment().effect());
    }
}
