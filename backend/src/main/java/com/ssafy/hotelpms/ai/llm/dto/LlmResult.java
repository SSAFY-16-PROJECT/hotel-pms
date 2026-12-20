package com.ssafy.hotelpms.ai.llm.dto;

// LLM 호출 결과. 값이 없으면 부른 쪽이 규칙 결과로 물러남(FR-AI-06)
public record LlmResult<T>(T value, Outcome outcome) {

    public enum Outcome {
        OK,             // LLM 응답
        CACHED,         // 5분 캐시 응답. 상한에 세지 않음
        DISABLED,       // 키가 없어 부르지 않음
        LIMIT_EXCEEDED, // 하루 호출 상한을 넘어 부르지 않음
        TOO_LARGE,      // 요청당 토큰 상한을 넘어 부르지 않음
        NO_TIME,        // 남은 시간이 없어 부르지 않거나 다시 보내지 않음
        FAILED          // 오류·시간 초과·형식 오류(1회 다시 보낸 뒤)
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
