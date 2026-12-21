package com.ssafy.hotelpms.channel.inbound.dto;

import java.util.UUID;

public record ReservationNotifResponse(
        UUID messageId,
        String result,
        String reservationNo,
        String holdReason,
        String note) {
}
