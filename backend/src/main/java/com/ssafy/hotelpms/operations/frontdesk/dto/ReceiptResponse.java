package com.ssafy.hotelpms.operations.frontdesk.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

// OP-20 응답(OP-09 receipt 공용)
public record ReceiptResponse(
        long folioId,
        String hotelName,
        OffsetDateTime issuedAt,
        String reservationNo,
        String guestName,
        List<String> roomNos,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        int nights,
        List<ReceiptItem> items,
        long balance) {

    public record ReceiptItem(LocalDate businessDate, String label, long amount, boolean adjusted) {
    }
}
