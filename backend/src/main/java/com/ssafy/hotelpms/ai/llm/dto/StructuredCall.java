package com.ssafy.hotelpms.ai.llm.dto;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Predicate;

// accepts: 형식은 맞지만 내용이 틀린 응답을 다시 요청할 때 씀. 없으면 null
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
