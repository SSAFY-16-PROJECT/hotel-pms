package com.ssafy.hotelpms.contract.reservation;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;

public interface ReservationQueryContract {

    List<ReservationView> findReservations(Collection<Long> reservationIds);

    List<ReservationView> findFrontDesk(LocalDate businessDate);

    List<ReservationView> findStaying(LocalDate from, LocalDate to);

    List<ReservationView> findByGuest(long guestId);

    List<GuestStayCount> countStays(Collection<Long> guestIds);

    NoShowPreview previewNoShow(long reservationId, LocalDate businessDate);

    record GuestStayCount(long guestId, int checkedOutCount, LocalDate lastStayDate) {
    }

    record NoShowPreview(long reservationId, long penaltyAmount, long refundAmount) {
    }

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
