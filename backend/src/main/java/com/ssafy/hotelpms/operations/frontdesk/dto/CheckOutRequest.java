package com.ssafy.hotelpms.operations.frontdesk.dto;

import jakarta.validation.constraints.NotNull;

public record CheckOutRequest(@NotNull Integer version) {
}
