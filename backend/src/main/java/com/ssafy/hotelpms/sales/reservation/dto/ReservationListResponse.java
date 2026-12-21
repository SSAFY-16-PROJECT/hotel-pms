package com.ssafy.hotelpms.sales.reservation.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record ReservationListResponse(
        List<Item> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        List<ArrivalCount> arrivalCounts) {

    public record Item(
            long id,
            String reservationNo,
            long guestId,
            String guestName,
            boolean nameCheckNeeded,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            int nights,
            String roomTypeCode,
            String roomNo,
            int adults,
            int children,
            String status,
            String source,
            String otaReservationNo,
            long totalAmount,
            OffsetDateTime cancelledAt,
            boolean overbookingAffected) {
    }

    public record ArrivalCount(LocalDate date, long count) {
    }
}
