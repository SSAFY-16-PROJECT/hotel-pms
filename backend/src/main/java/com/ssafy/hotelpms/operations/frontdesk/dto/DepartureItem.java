package com.ssafy.hotelpms.operations.frontdesk.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;

// OP-03 행
public record DepartureItem(
        long reservationId,
        String reservationNo,
        String status,
        String source,
        long guestId,
        String guestName,
        String guestPhone,
        String roomNo,
        String roomTypeCode,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        int nights,
        Long folioId,
        long balance,
        int lateMinutes,
        OffsetDateTime checkedOutAt) {
}
