package com.ssafy.hotelpms.contract.query;

import java.time.LocalDate;
import java.util.List;

public interface SalesQueryContract {

    List<ReservationItem> searchReservations(ReservationSearch condition);

    List<Availability> findAvailability(LocalDate from, LocalDate to);

    List<ChannelSales> findChannelSales(LocalDate from, LocalDate to);

    List<StopSell> findStopSells(LocalDate from, LocalDate to);

    List<OverbookingCase> findOpenOverbookings();

    record ReservationSearch(LocalDate from, LocalDate to, String status, String source, Long guestId) {
    }

    record ReservationItem(
            long reservationId,
            String reservationNo,
            long guestId,
            String roomTypeCode,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            String status,
            String source,
            long totalAmount) {
    }

    record Availability(LocalDate date, String roomTypeCode, int totalRooms, int soldRooms, int availableRooms) {
    }

    record ChannelSales(String source, int reservationCount, long revenue) {
    }

    record StopSell(LocalDate date, String roomTypeCode) {
    }

    record OverbookingCase(long caseId, LocalDate date, String roomTypeCode, int overCount, String status) {
    }
}
