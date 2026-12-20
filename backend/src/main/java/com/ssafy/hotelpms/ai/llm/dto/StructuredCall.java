package com.ssafy.hotelpms.ai.llm.dto;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Predicate;

// 구조화 출력 호출 한 번(FR-AI-07). 저가 모델(light)로 부름(D-05)
// user는 LLM 모듈이 한 번 더 연락처를 가림. 이름·전화·이메일·신분증은 넣지 않음(BR-12)
// deadline이 있으면 그때까지 남은 시간 안에서만 부르고 다시 보냄(AP-01 전체 30초)
// accepts는 형식은 맞지만 내용이 틀린 응답(모르는 예약 id 등)을 형식 오류처럼 다시 요청하게 함. 없으면 null
public record StructuredCall<T>(
        String feature,
        String system,
        String user,
        Class<T> type,
        int maxOutputTokens,
        UUID batchId,
        Long requestedBy,
        Instant deadline,
        Predicate<T> accepts) {
}
