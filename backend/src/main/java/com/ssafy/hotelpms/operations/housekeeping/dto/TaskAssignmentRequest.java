package com.ssafy.hotelpms.operations.housekeeping.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

// assigneeId가 null이면 미배정으로 되돌림
public record TaskAssignmentRequest(
        @NotNull Long taskId,
        Long assigneeId,
        @Min(1) @Max(Short.MAX_VALUE) Integer seq,
        @NotNull Integer version) {
}
