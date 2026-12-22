package com.ssafy.hotelpms.ai.llm.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.tool.ToolCallback;

public record ToolChatCall<T>(
        String feature,
        String system,
        List<Message> history,
        String user,
        List<ToolCallback> toolCallbacks,
        Map<String, Object> toolContext,
        Class<T> outputType,
        int maxOutputTokens,
        Instant deadline,
        UUID batchId,
        Long requestedBy,
        BooleanSupplier stopAfterTools) {
}
