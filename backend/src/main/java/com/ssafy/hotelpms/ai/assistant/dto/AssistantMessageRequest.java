package com.ssafy.hotelpms.ai.assistant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AssistantMessageRequest(
        @NotBlank(message = "질문을 입력하십시오")
        @Size(max = 2000, message = "2,000자 이내로 입력하십시오")
        String content) {
}
