package com.ssafy.hotelpms.operations.frontdesk.dto;

import java.time.OffsetDateTime;

// OP-09 응답: 다이얼로그가 영수증 모드로 바뀔 때 receipt를 그대로 씀
public record CheckOutResponse(
        long reservationId,
        String status,
        int version,
        String roomNo,
        OffsetDateTime checkedOutAt,
        ReceiptResponse receipt) {
}
