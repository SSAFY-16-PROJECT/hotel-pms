package com.ssafy.hotelpms.operations.room.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;

public record RoomStayer(
        long reservationId,
        String reservationNo,
        String guestName,
        LocalDate checkOutDate,
        OffsetDateTime checkOutDueAt) {
}
