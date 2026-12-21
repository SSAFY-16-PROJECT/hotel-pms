package com.ssafy.hotelpms.sales.reservation.dto;

import java.time.OffsetDateTime;
import java.util.List;
import tools.jackson.databind.JsonNode;

public record ReservationHistoryItem(
        long id,
        OffsetDateTime createdAt,
        String targetType,
        String actorType,
        String actorName,
        String action,
        List<Change> changes,
        String reason) {

    public record Change(String field, JsonNode before, JsonNode after) {
    }
}
