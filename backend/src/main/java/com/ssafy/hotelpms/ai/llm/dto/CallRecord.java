package com.ssafy.hotelpms.ai.llm.dto;

import java.util.UUID;

public record CallRecord(
        String feature,
        String model,
        String inputSummary,
        String output,
        String toolCalls,
        Integer latencyMs,
        Integer promptTokens,
        Integer completionTokens,
        boolean success,
        boolean cached,
        String error,
        UUID batchId,
        Long createdBy) {
}
