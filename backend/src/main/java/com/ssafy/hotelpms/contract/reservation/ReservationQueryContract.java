package com.ssafy.hotelpms.contract.reservation;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;

public interface ReservationQueryContract {

    List<ReservationView> findReservations(Collection<Long> reservationIds);

    record ReservationView(
            long reservationId,
            String reservationNo,
            String status,
            String source,
            String otaReservationNo,
            long guestId,
            String bookedGuestName,
            long bookedRoomTypeId,
            long roomTypeId,
            String ratePlanCode,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            int adults,
            int children,
            String specialRequest,
            LocalTime eta,
            String cancelPolicy,
            long totalAmount,
            int version) {
    }
}
