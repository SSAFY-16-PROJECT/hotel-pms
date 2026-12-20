package com.ssafy.hotelpms.sales.reservation.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record ChangeQuoteResponse(
        Current current,
        Proposed proposed,
        List<NightRow> nightRows,
        long newTotalAmount,
        long difference,
        long additionalPrepaidAmount,
        long penaltyAmount,
        long refundAmount,
        String refundMethod,
        OffsetDateTime freeCancelDeadline,
        boolean deadlinePassed,
        Assignment assignment,
        List<RoomTypeOption> roomTypeOptions,
        boolean changeable,
        String blockCode,
        String blockMessage) {

    public record Current(LocalDate checkInDate, LocalDate checkOutDate, int nights, long roomTypeId,
                          String roomTypeCode, long totalAmount) {
    }

    public record Proposed(LocalDate checkInDate, LocalDate checkOutDate, int nights, long roomTypeId,
                           String roomTypeCode, int adults, int children) {
    }

    public record NightRow(LocalDate stayDate, Long amount, String kind) {
    }

    public record Assignment(String roomNo, String effect, String releaseReason, LocalDate conflictDate) {
    }

    public record RoomTypeOption(long roomTypeId, String code, String nameKo, int maxOccupancy, int available,
                                 boolean selectable) {
    }
}
