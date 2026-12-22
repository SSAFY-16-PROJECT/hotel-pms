package com.ssafy.hotelpms.operations.housekeeping.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record TaskAssignmentRequest(
        @NotNull Long taskId,
        Long assigneeId,
        @Min(1) @Max(Short.MAX_VALUE) Integer seq,
        @NotNull Integer version) {
}
