package com.ssafy.hotelpms.sales.reservation.dto;

import com.ssafy.hotelpms.sales.reservation.domain.Reservation;
import java.time.LocalDate;

public record ReservationCreateResponse(
        long id,
        String reservationNo,
        String status,
        long roomTypeId,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        long totalAmount,
        int version,
        boolean nameCheckNeeded) {

    public static ReservationCreateResponse of(Reservation reservation, boolean nameCheckNeeded) {
        return new ReservationCreateResponse(reservation.getId(), reservation.getReservationNo(),
                reservation.getStatus().name(), reservation.getRoomTypeId(), reservation.getCheckInDate(),
                reservation.getCheckOutDate(), reservation.getTotalAmount(), reservation.getVersion(),
                nameCheckNeeded);
    }
}
