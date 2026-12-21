package com.ssafy.hotelpms.sales.reservation.dto;

import com.ssafy.hotelpms.sales.reservation.domain.Reservation;
import java.time.LocalDate;

public record ReservationCancelResponse(
        long id,
        String reservationNo,
        String status,
        long roomTypeId,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        long totalAmount,
        int version,
        long penaltyAmount,
        long refundAmount,
        String refundMethod) {

    public static ReservationCancelResponse of(Reservation reservation, long penaltyAmount, long refundAmount,
            String refundMethod) {
        return new ReservationCancelResponse(reservation.getId(), reservation.getReservationNo(),
                reservation.getStatus().name(), reservation.getRoomTypeId(), reservation.getCheckInDate(),
                reservation.getCheckOutDate(), reservation.getTotalAmount(), reservation.getVersion(), penaltyAmount,
                refundAmount, refundMethod);
    }
}
