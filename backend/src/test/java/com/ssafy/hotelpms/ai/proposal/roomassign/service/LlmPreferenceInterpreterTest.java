package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.hotelpms.ai.llm.dto.LlmResult;
import com.ssafy.hotelpms.ai.llm.dto.LlmResult.Outcome;
import com.ssafy.hotelpms.ai.llm.dto.StructuredCall;
import com.ssafy.hotelpms.ai.llm.prompt.Prompts;
import com.ssafy.hotelpms.ai.llm.service.LlmGateway;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.Preference;
import com.ssafy.hotelpms.ai.proposal.roomassign.service.LlmPreferenceInterpreter.Interpretation;
import com.ssafy.hotelpms.ai.proposal.roomassign.service.LlmPreferenceInterpreter.Item;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class LlmPreferenceInterpreterTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 4);
    private static final UUID BATCH = UUID.randomUUID();
    private static final Instant DEADLINE = Instant.parse("2026-12-04T05:00:25Z");

    LlmGateway gateway;
    LlmPreferenceInterpreter interpreter;
    List<StructuredCall<Interpretation>> calls;
    List<LlmResult<Interpretation>> answers;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        gateway = mock(LlmGateway.class);
        interpreter = new LlmPreferenceInterpreter(gateway, new FallbackPreferenceInterpreter(), new Prompts(),
                JsonMapper.builder().build());
        calls = new ArrayList<>();
        answers = new ArrayList<>();
        when(gateway.structured(any())).thenAnswer(invocation -> {
            StructuredCall<Interpretation> call = invocation.getArgument(0);
            calls.add(call);
            return answers.isEmpty() ? LlmResult.fail(Outcome.FAILED) : answers.removeFirst();
        });
    }

    @Test
    @DisplayName("요청 글이 있는 예약만 id와 가린 글로 보내고, 받은 태그로 선호를 만든다")
    void interpretsRequests() {
        answers.add(LlmResult.of(new Interpretation(List.of(
                new Item(1, List.of("HIGH_FLOOR", "FAR_ELEVATOR", "AWAY_FROM_ROAD")),
                new Item(3, List.of()))), false));

        Map<Long, Preference> result = interpreter.interpret(List.of(
                arrival(1, "조용한 방 부탁, [연락처]로 연락", null),
                arrival(2, null, null),
                arrival(3, "기념일입니다", "  ")), BATCH, 9L, DEADLINE);

        assertThat(result.get(1L)).isEqualTo(new Preference(List.of("HIGH_FLOOR", "FAR_ELEVATOR", "AWAY_FROM_ROAD"),
                true));
        assertThat(result.get(2L)).isEqualTo(Preference.none());
        assertThat(result.get(3L)).isEqualTo(new Preference(List.of(), true));

        StructuredCall<Interpretation> call = calls.getFirst();
        assertThat(call.feature()).isEqualTo("AI-1");
        assertThat(call.batchId()).isEqualTo(BATCH);
        assertThat(call.requestedBy()).isEqualTo(9L);
        assertThat(call.deadline()).isEqualTo(DEADLINE);
        assertThat(call.user()).isEqualTo("[{\"reservationId\":1,\"request\":\"조용한 방 부탁, [연락처]로 연락\",\"memo\":null},"
                + "{\"reservationId\":3,\"request\":\"기념일입니다\",\"memo\":null}]");
    }

    @Test
    @DisplayName("모르는 태그와 서로 반대인 태그는 버린다(BR-13)")
    void dropsUnknownAndOpposite() {
        answers.add(LlmResult.of(new Interpretation(List.of(
                new Item(1, List.of("HIGH_FLOOR", "LOW_FLOOR", "CONNECTING", "BATHTUB")))), false));

        Map<Long, Preference> result = interpreter.interpret(List.of(arrival(1, "욕조, 층은 아무거나", null)),
                BATCH, 9L, DEADLINE);

        assertThat(result.get(1L).tags()).containsExactly("BATHTUB");
        assertThat(result.get(1L).parsed()).isTrue();
    }

    @Test
    @DisplayName("LLM이 실패하거나 상한을 넘으면 요청이 있는 예약은 해석 실패(선호 없음)로 물러난다")
    void fallsBackOnFailure() {
        answers.add(LlmResult.fail(Outcome.LIMIT_EXCEEDED));

        Map<Long, Preference> result = interpreter.interpret(List.of(
                arrival(1, "고층", null), arrival(2, null, null)), BATCH, 9L, DEADLINE);

        assertThat(result.get(1L)).isEqualTo(Preference.failed());
        assertThat(result.get(2L)).isEqualTo(Preference.none());
    }

    @Test
    @DisplayName("요청 글이 하나도 없으면 LLM을 부르지 않는다")
    void skipsWithoutRequests() {
        Map<Long, Preference> result = interpreter.interpret(List.of(arrival(1, null, null)), BATCH, 9L, DEADLINE);

        assertThat(result.get(1L)).isEqualTo(Preference.none());
        verify(gateway, never()).structured(any());
    }

    @Test
    @DisplayName("보낸 예약을 빠짐없이 한 번씩 돌려준 응답만 받는다")
    void acceptsOnlyExactAnswer() {
        interpreter.interpret(List.of(arrival(1, "고층", null), arrival(2, "욕조", null)), BATCH, 9L, DEADLINE);
        var accepts = calls.getFirst().accepts();

        assertThat(accepts.test(new Interpretation(List.of(new Item(1, List.of()), new Item(2, List.of())))))
                .isTrue();
        assertThat(accepts.test(new Interpretation(List.of(new Item(1, List.of()))))).isFalse();
        assertThat(accepts.test(new Interpretation(List.of(new Item(1, List.of()), new Item(3, List.of())))))
                .isFalse();
        assertThat(accepts.test(new Interpretation(List.of(new Item(1, List.of()), new Item(1, List.of())))))
                .isFalse();
        assertThat(accepts.test(new Interpretation(null))).isFalse();
    }

    @Test
    @DisplayName("입력이 길면 나눠 보내고, 실패한 묶음만 해석 실패가 된다. 글은 300자로 자른다")
    void splitsLongInput() {
        String longText = "가".repeat(500);
        List<ArrivalRequest> arrivals = new ArrayList<>();
        for (long id = 1; id <= 8; id++) {
            arrivals.add(arrival(id, longText, null));
        }
        answers.add(LlmResult.fail(Outcome.FAILED));
        answers.add(LlmResult.of(new Interpretation(List.of(new Item(6, List.of("CORNER")),
                new Item(7, List.of()), new Item(8, List.of()))), false));

        Map<Long, Preference> result = interpreter.interpret(arrivals, BATCH, 9L, DEADLINE);

        assertThat(calls).hasSize(2);
        assertThat(calls).allSatisfy(call -> assertThat(call.user().length()).isLessThanOrEqualTo(1800));
        assertThat(calls.getFirst().user()).doesNotContain("가".repeat(301));
        assertThat(result.get(1L)).isEqualTo(Preference.failed());
        assertThat(result.get(5L)).isEqualTo(Preference.failed());
        assertThat(result.get(6L).tags()).containsExactly("CORNER");
    }

    private static ArrivalRequest arrival(long id, String specialRequest, String memo) {
        return new ArrivalRequest(id, "R-" + id, 100 + id, 1, 1, DAY, DAY.plusDays(1), 2, LocalTime.of(15, 0),
                OffsetDateTime.parse("2026-12-04T15:00:00+09:00"), specialRequest, memo, false, 0);
    }
}
