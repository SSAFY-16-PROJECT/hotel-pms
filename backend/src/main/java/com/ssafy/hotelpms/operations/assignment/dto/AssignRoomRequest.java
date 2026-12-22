package com.ssafy.hotelpms.operations.assignment.dto;

import jakarta.validation.constraints.NotNull;

public record AssignRoomRequest(
        @NotNull Long roomId,
        @NotNull Integer version) {
}
