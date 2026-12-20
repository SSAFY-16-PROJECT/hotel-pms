package com.ssafy.hotelpms.operations.room.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalTime;
import java.time.OffsetDateTime;

public record RoomArrival(
        long reservationId,
        String reservationNo,
        String guestName,
        @JsonFormat(pattern = "HH:mm") LocalTime eta,
        OffsetDateTime arrivalAt) {
}
