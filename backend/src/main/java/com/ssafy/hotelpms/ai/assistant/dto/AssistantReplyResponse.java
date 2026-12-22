package com.ssafy.hotelpms.ai.assistant.dto;

import java.time.OffsetDateTime;

public record AssistantReplyResponse(Question question, AssistantAnswer answer) {

    public record Question(String content, String userName, OffsetDateTime createdAt) {
    }
}
