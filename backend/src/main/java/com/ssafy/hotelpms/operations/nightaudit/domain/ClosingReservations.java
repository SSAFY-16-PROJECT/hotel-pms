package com.ssafy.hotelpms.operations.nightaudit.domain;

import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import java.time.LocalDate;
import java.util.List;

public record ClosingReservations(
        LocalDate businessDate,
        List<ReservationView> departures,
        List<ReservationView> arrivals,
        List<ReservationView> staying) {

    private static final String CONFIRMED = "CONFIRMED";
    private static final String IN_HOUSE = "IN_HOUSE";

    public static ClosingReservations of(LocalDate businessDate, List<ReservationView> frontDesk) {
        List<ReservationView> inHouse = frontDesk.stream()
                .filter(reservation -> IN_HOUSE.equals(reservation.status()))
                .toList();
        return new ClosingReservations(businessDate,
                inHouse.stream().filter(reservation -> !reservation.checkOutDate().isAfter(businessDate)).toList(),
                frontDesk.stream()
                        .filter(reservation -> CONFIRMED.equals(reservation.status()))
                        .filter(reservation -> reservation.checkInDate().equals(businessDate))
                        .toList(),
                inHouse.stream().filter(reservation -> reservation.checkOutDate().isAfter(businessDate)).toList());
    }

    public List<ReservationView> stayingOver() {
        LocalDate nextBusinessDate = businessDate.plusDays(1);
        return staying.stream()
                .filter(reservation -> reservation.checkOutDate().isAfter(nextBusinessDate))
                .toList();
    }
}
