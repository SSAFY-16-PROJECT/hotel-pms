package com.ssafy.hotelpms.ai.llm.dto;

public record LlmResult<T>(T value, Outcome outcome) {

    public enum Outcome {
        OK,
        CACHED,
        DISABLED,
        LIMIT_EXCEEDED,
        TOO_LARGE,
        NO_TIME,
        FAILED
    }

    public static <T> LlmResult<T> of(T value, boolean cached) {
        return new LlmResult<>(value, cached ? Outcome.CACHED : Outcome.OK);
    }

    public static <T> LlmResult<T> fail(Outcome outcome) {
        return new LlmResult<>(null, outcome);
    }

    public boolean isPresent() {
        return value != null;
    }
}
