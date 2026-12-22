package com.ssafy.hotelpms.ai.assistant.domain;

import java.time.LocalDateTime;

public record MemoryEntry(MemoryType type, String content, LocalDateTime timestamp) {
}
