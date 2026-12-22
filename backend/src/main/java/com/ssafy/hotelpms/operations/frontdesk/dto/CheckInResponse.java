package com.ssafy.hotelpms.operations.frontdesk.dto;

import java.time.OffsetDateTime;

public record CheckInResponse(
        long reservationId,
        String status,
        int version,
        long guestId,
        String roomNo,
        OffsetDateTime checkedInAt,
        boolean earlyCheckIn,
        long folioId) {
}
