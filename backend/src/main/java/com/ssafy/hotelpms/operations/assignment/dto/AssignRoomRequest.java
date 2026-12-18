package com.ssafy.hotelpms.operations.assignment.dto;

import jakarta.validation.constraints.NotNull;

// OP-07 요청
public record AssignRoomRequest(
        @NotNull Long roomId,
        @NotNull Integer version) {
}
