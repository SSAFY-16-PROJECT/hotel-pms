package com.ssafy.hotelpms.contract.reservation;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public interface ArrivalQueryContract {

    List<Arrival> findArrivals(LocalDate checkInDate);

    record Arrival(
            long reservationId,
            long guestId,
            long bookedRoomTypeId,
            long roomTypeId,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            int adults,
            int children,
            String specialRequest,
            LocalTime eta,
            int version) {
    }
}
