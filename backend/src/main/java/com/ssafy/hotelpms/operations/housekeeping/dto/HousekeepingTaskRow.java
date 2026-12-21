package com.ssafy.hotelpms.operations.housekeeping.dto;

import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingPriority;
import java.time.OffsetDateTime;

public record HousekeepingTaskRow(
        long id,
        long roomId,
        String roomNo,
        int floor,
        String roomTypeCode,
        String taskType,
        String status,
        Long assigneeId,
        String assigneeName,
        Integer seq,
        OffsetDateTime startedAt,
        OffsetDateTime doneAt,
        String skipReason,
        HousekeepingPriority priority,
        Long aiProposalId,
        int version) {
}
