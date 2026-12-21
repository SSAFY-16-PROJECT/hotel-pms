package com.ssafy.hotelpms.operations.housekeeping.dto;

import java.time.OffsetDateTime;

public record MyTaskChangeResponse(
        long taskId,
        String status,
        OffsetDateTime startedAt,
        OffsetDateTime doneAt,
        String skipReason,
        long roomId,
        String roomNo,
        String hkStatus) {
}
