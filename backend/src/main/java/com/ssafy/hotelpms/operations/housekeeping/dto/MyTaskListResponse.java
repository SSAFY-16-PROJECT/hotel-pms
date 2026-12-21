package com.ssafy.hotelpms.operations.housekeeping.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record MyTaskListResponse(
        LocalDate businessDate,
        String userName,
        int totalCount,
        int remainingCount,
        List<MyTask> tasks) {

    public record MyTask(
            long id,
            long roomId,
            String roomNo,
            String roomTypeCode,
            String taskType,
            String status,
            Integer seq,
            OffsetDateTime startedAt,
            OffsetDateTime doneAt,
            String skipReason,
            Arrival arrival,
            String roomMemo) {
    }

    // 게스트는 이름만(권한 표)
    public record Arrival(String guestName, OffsetDateTime arrivalAt) {
    }
}
