package com.ssafy.hotelpms.ai.llm.dto;

public record ToolChatResult<T>(Outcome outcome, T value, int toolCallCount) {

    public enum Outcome {
        OK,
        RETURNED_DIRECT,
        DISABLED,
        TOO_LARGE,
        LIMIT_EXCEEDED,
        TOOL_LIMIT,
        NO_TIME,
        FAILED
    }

    public static <T> ToolChatResult<T> ok(T value, int toolCallCount) {
        return new ToolChatResult<>(Outcome.OK, value, toolCallCount);
    }

    public static <T> ToolChatResult<T> end(Outcome outcome, int toolCallCount) {
        return new ToolChatResult<>(outcome, null, toolCallCount);
    }
}
