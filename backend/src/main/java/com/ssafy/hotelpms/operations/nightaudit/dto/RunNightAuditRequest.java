package com.ssafy.hotelpms.operations.nightaudit.dto;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.Set;

public record RunNightAuditRequest(
        @NotNull LocalDate businessDate,
        @NotNull Set<@NotNull Long> noShowReservationIds) {
}
