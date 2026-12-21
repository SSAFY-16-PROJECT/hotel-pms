package com.ssafy.mockota.booking;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

public record BookingResponse(
        String otaReservationNo,
        int revision,
        String status,
        String productCode,
        String productName,
        String cancelPolicy,
        Integer freeCancelDays,
        OffsetDateTime freeCancelUntil,
        LocalDate checkIn,
        LocalDate checkOut,
        int nights,
        int adults,
        int children,
        String guestName,
        boolean emailHidden,
        String nationality,
        LocalTime eta,
        String specialRequest,
        List<NightAmount> nightlyAmounts,
        long totalAmount,
        long commissionAmount,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        OffsetDateTime cancelledAt,
        String cancelReason) {

    public record NightAmount(LocalDate stayDate, long amount) {
    }
}
