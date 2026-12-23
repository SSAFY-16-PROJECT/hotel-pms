package com.ssafy.hotelpms.common.audit.dto;

import java.time.OffsetDateTime;
import tools.jackson.databind.JsonNode;

public record AuditLogItem(
        long id,
        OffsetDateTime createdAt,
        String actorType,
        Long actorId,
        String actorName,
        String action,
        String targetType,
        long targetId,
        String targetLabel,
        String reservationNo,
        String roomNo,
        JsonNode before,
        JsonNode after,
        String reason) {
}
