package com.ssafy.hotelpms.operations.frontdesk.dto;

import java.time.LocalDate;

// OP-04 행
public record InHouseItem(
        long reservationId,
        String reservationNo,
        String source,
        long guestId,
        String guestName,
        String guestPhone,
        Long roomId,
        String roomNo,
        String roomTypeCode,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        int nightsLeft,
        Long folioId,
        long balance,
        long amountDue,
        String hkStatus,
        String roomStatusCode) {
}
