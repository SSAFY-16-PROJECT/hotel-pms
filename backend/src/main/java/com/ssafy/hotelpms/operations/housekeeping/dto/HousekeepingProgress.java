package com.ssafy.hotelpms.operations.housekeeping.dto;

import java.time.OffsetDateTime;

// OP-02·05·06 room.housekeeping
public record HousekeepingProgress(
        long taskId,
        String status,
        String assigneeName,
        Integer queuePosition,
        OffsetDateTime expectedDoneAt) {
}
