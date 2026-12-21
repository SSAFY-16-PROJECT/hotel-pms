package com.ssafy.hotelpms.sales.reservation.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;

public record OtaBookingCommand(
        String otaReservationNo,
        int revision,
        long roomTypeId,
        long ratePlanId,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        int adults,
        int children,
        LocalTime eta,
        String specialRequest,
        long totalAmount,
        long commissionAmount,
        Map<LocalDate, Long> nightAmounts,
        String guestName,
        String guestPhone,
        String guestEmail,
        String guestNationality) {
}
