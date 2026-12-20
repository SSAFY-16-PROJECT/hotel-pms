package com.ssafy.hotelpms.ai.llm.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

// application.yml의 pms.ai. 화면에서 보거나 고치지 않음(FR-AI-08, D-37)
@ConfigurationProperties("pms.ai")
public record AiProperties(
        int dailyCallLimit,
        int maxTokensPerRequest,
        int maxToolCallsPerQuestion,
        Duration cacheTtl,
        Duration lightTimeout,
        Models models,
        String reasoningEffort) {

    // light: 해석·이유 문장, assistant: 비서(D-05)
    public record Models(String light, String assistant) {
    }

    // 추론형 모델은 temperature를 기본값(1)만 받고, 대신 추론 강도를 받음(OpenAI gpt-5·o 계열)
    public static boolean isReasoningModel(String model) {
        return model != null && (model.startsWith("gpt-5") || model.matches("^o\\d.*"));
    }
}
