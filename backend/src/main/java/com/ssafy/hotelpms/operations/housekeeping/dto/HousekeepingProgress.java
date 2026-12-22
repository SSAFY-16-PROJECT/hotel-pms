package com.ssafy.hotelpms.operations.housekeeping.dto;

import java.time.OffsetDateTime;

public record HousekeepingProgress(
        long taskId,
        String status,
        String assigneeName,
        Integer queuePosition,
        OffsetDateTime expectedDoneAt) {
}
