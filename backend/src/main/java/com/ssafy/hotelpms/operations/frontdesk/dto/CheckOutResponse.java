package com.ssafy.hotelpms.operations.frontdesk.dto;

import java.time.OffsetDateTime;

public record CheckOutResponse(
        long reservationId,
        String status,
        int version,
        String roomNo,
        OffsetDateTime checkedOutAt,
        ReceiptResponse receipt) {
}
