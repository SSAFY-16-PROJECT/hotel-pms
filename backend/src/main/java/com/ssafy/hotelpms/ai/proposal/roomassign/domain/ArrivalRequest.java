package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

public record ArrivalRequest(
        long reservationId,
        String reservationNo,
        long guestId,
        long bookedRoomTypeId,
        long roomTypeId,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        int guests,
        LocalTime eta,
        OffsetDateTime arrivalAt,
        String specialRequest,
        String preferenceMemo,
        boolean revisit,
        int version) {

    public boolean hasRequestText() {
        return isPresent(specialRequest) || isPresent(preferenceMemo);
    }

    private static boolean isPresent(String text) {
        return text != null && !text.isBlank();
    }
}
