package com.ssafy.hotelpms.operations.frontdesk.dto;

import java.time.OffsetDateTime;

// OP-08 응답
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
