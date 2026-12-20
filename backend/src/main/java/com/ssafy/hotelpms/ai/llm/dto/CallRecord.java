package com.ssafy.hotelpms.ai.llm.dto;

import java.util.UUID;

// ai_call_log 한 줄(FR-AI-05). 입력·출력은 연락처를 가린 값만(BR-12, D-37)
// 승인·거절 결과는 복사하지 않고 batchId로 ai_proposal과 이어 봄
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
