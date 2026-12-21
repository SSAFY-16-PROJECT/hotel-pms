package com.ssafy.hotelpms.ai.llm.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("pms.ai")
public record AiProperties(
        int dailyCallLimit,
        int maxTokensPerRequest,
        int maxToolCallsPerQuestion,
        Duration cacheTtl,
        Duration lightTimeout,
        Models models,
        String reasoningEffort,
        Duration assistantTimeout,
        Duration proposalTtl) {

    public record Models(String light, String assistant) {
    }

    // 추론형 모델은 temperature 0을 거부하고 추론 강도를 받음
    public static boolean isReasoningModel(String model) {
        return model != null && (model.startsWith("gpt-5") || model.matches("^o\\d.*"));
    }
}
