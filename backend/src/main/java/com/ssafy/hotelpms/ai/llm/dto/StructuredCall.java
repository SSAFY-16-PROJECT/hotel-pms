package com.ssafy.hotelpms.ai.llm.dto;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Predicate;

public record StructuredCall<T>(
        String feature,
        String system,
        String user,
        Class<T> type,
        int maxOutputTokens,
        UUID batchId,
        Long requestedBy,
        Instant deadline,
        Predicate<T> accepts) {
}
