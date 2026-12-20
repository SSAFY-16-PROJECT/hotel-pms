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
        Models models) {

    // light: 해석·이유 문장, assistant: 비서(D-05)
    public record Models(String light, String assistant) {
    }
}
