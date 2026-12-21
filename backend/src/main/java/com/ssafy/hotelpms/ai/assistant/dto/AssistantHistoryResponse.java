package com.ssafy.hotelpms.ai.assistant.dto;

import java.time.LocalDate;
import java.util.List;

public record AssistantHistoryResponse(LocalDate businessDate, String userName, List<HistoryMessage> messages) {
}
