package com.ssafy.hotelpms.operations.frontdesk.dto;

import jakarta.validation.constraints.NotNull;

// OP-09 요청
public record CheckOutRequest(@NotNull Integer version) {
}
