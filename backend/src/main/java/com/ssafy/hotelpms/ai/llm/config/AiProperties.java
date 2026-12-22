package com.ssafy.hotelpms.ai.llm.config;

import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
        String assistantReasoningEffort,
        Duration assistantTimeout,
        Duration proposalTtl) {

    private static final Pattern GPT_VERSION = Pattern.compile("^gpt-(\\d+)");

    public record Models(String light, String assistant, String assistantFallback) {
    }

    public static boolean isReasoningModel(String model) {
        if (model == null) {
            return false;
        }
        Matcher version = GPT_VERSION.matcher(model);
        if (version.find()) {
            return Integer.parseInt(version.group(1)) >= 5;
        }
        return model.matches("^o\\d.*");
    }
}
