package com.ssafy.hotelpms.common.audit.dto;

import java.time.LocalDate;

public record AuditLogSearchQuery(
        LocalDate from,
        LocalDate to,
        String actorType,
        Long actorId,
        String action,
        String targetType,
        Long targetId,
        int page,
        int size) {
}
