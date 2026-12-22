package com.ssafy.hotelpms.ai.assistant.dto;

import java.time.OffsetDateTime;

public record HistoryMessage(String type, String content, OffsetDateTime createdAt) {
}
