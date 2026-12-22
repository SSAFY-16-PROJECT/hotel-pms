package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.hotelpms.ai.llm.dto.LlmResult;
import com.ssafy.hotelpms.ai.llm.dto.LlmResult.Outcome;
import com.ssafy.hotelpms.ai.llm.dto.StructuredCall;
import com.ssafy.hotelpms.ai.llm.prompt.Prompts;
import com.ssafy.hotelpms.ai.llm.service.LlmGateway;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.Preference;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Allocation;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomOption;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomScorer;
import com.ssafy.hotelpms.ai.proposal.roomassign.service.LlmReasonWriter.Item;
import com.ssafy.hotelpms.ai.proposal.roomassign.service.LlmReasonWriter.Reasons;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

class LlmReasonWriterTest {

    private static final OffsetDateTime ARRIVAL = OffsetDateTime.parse("2026-12-04T15:00:00+09:00");
    private static final UUID BATCH = UUID.randomUUID();
    private static final Instant DEADLINE = Instant.parse("2026-12-04T05:00:25Z");
    private static final Preference QUIET = Preference.parsed(List.of("HIGH_FLOOR", "FAR_ELEVATOR",
            "AWAY_FROM_ROAD"));
    private static final RoomOption ROOM_908 = new RoomOption(908, "908", 9, "STD",
            List.of("HIGH_FLOOR", "FAR_ELEVATOR"), true, null, null, 0);
    private static final RoomOption UPGRADE_402 = new RoomOption(402, "402", 4, "SUP", List.of(), false, null,
            2L, 1);

    LlmGateway gateway;
    LlmReasonWriter writer;
    List<StructuredCall<Reasons>> calls;
    List<LlmResult<Reasons>> answers;

    @BeforeEach
    void setUp() {
        gateway = mock(LlmGateway.class);
        writer = new LlmReasonWriter(gateway, new TemplateReasonWriter(), new Prompts(), JsonMapper.builder().build());
        calls = new ArrayList<>();
        answers = new ArrayList<>();
        when(gateway.structured(any())).thenAnswer(invocation -> {
            calls.add(invocation.getArgument(0));
            return answers.isEmpty() ? LlmResult.fail(Outcome.FAILED) : answers.removeFirst();
        });
    }

    @Test
    @DisplayName("코드가 정한 사실과 초안만 보내고, 받은 한 줄을 이유로 쓴다")
    void writesReasons() {
        answers.add(ok(new Item(1, "고층·조용한 방 요청 → 엘리베이터에서 먼 9층 908호, 청소 완료")));

        Map<Long, String> reasons = writer.write(List.of(allocation(1, QUIET, ROOM_908, "조용한 방, [연락처]")),
                BATCH, 9L, DEADLINE);

        assertThat(reasons.get(1L)).isEqualTo("고층·조용한 방 요청 → 엘리베이터에서 먼 9층 908호, 청소 완료");
        StructuredCall<Reasons> call = calls.getFirst();
        assertThat(call.feature()).isEqualTo("AI-1");
        assertThat(call.deadline()).isEqualTo(DEADLINE);
        assertThat(call.user()).isEqualTo("[{\"reservationId\":1,\"request\":\"조용한 방, [연락처]\","
                + "\"wanted\":\"고층·엘리베이터 원거리·도로 반대편\",\"matched\":\"고층·엘리베이터 원거리\","
                + "\"room\":\"9층 908호\",\"cleaning\":\"청소 완료\",\"revisit\":false,"
                + "\"draft\":\"고층·엘리베이터 원거리 요청 → 9층 908호, 청소 완료\"}]");
    }

    @Test
    @DisplayName("해석에 실패한 예약은 LLM 문장 앞에 코드가 '선호 해석 실패, 조건만 반영'을 붙인다")
    void keepsParseFailedNote() {
        answers.add(ok(new Item(1, "요청 확인 필요 → 9층 908호, 청소 완료")));

        Map<Long, String> reasons = writer.write(List.of(allocation(1, Preference.failed(), ROOM_908, "고층?")),
                BATCH, 9L, DEADLINE);

        assertThat(reasons.get(1L)).isEqualTo("선호 해석 실패, 조건만 반영. 요청 확인 필요 → 9층 908호, 청소 완료");
    }

    @Test
    @DisplayName("검사에 걸린 문장은 그 예약만 정형 문장으로 바꾼다")
    void fallsBackPerItem() {
        answers.add(ok(new Item(1, "고층 요청 → 9층 907호, 청소 완료"),
                new Item(2, "같은 타입 빈 방 없음 → SUP 무상 업그레이드 4층 402호")));

        Map<Long, String> reasons = writer.write(List.of(allocation(1, QUIET, ROOM_908, "조용한 방"),
                allocation(2, Preference.none(), UPGRADE_402, null)), BATCH, 9L, DEADLINE);

        assertThat(reasons.get(1L)).isEqualTo("고층·엘리베이터 원거리 요청 → 9층 908호, 청소 완료");
        assertThat(reasons.get(2L)).isEqualTo("같은 타입 빈 방 없음 → SUP 무상 업그레이드 4층 402호");
    }

    @Test
    @DisplayName("요청에 없고 맞추지도 못한 특징을 적은 문장은 정형 문장으로 바꾼다")
    void rejectsUnaskedFeature() {
        RoomOption room101 = new RoomOption(101, "101", 1, "STD", List.of("FAR_ELEVATOR"), true, null, null, 0);
        answers.add(ok(new Item(1, "고층·조용한 방 요청 → 엘리베이터에서 먼 1층 101호, 청소 완료"),
                new Item(2, "고층 요청, 맞는 빈 방 없음 → 1층 101호, 청소 완료")));

        Map<Long, String> reasons = writer.write(List.of(allocation(1, QUIET, room101, "조용한 방"),
                allocation(2, QUIET, room101, "고층의 조용한 방")), BATCH, 9L, DEADLINE);

        assertThat(reasons.get(1L)).isEqualTo("엘리베이터 원거리 요청 → 1층 101호, 청소 완료");
        assertThat(reasons.get(2L)).isEqualTo("고층 요청, 맞는 빈 방 없음 → 1층 101호, 청소 완료");
    }

    @Test
    @DisplayName("LLM이 실패하면 모두 정형 문장")
    void fallsBackOnFailure() {
        answers.add(LlmResult.fail(Outcome.NO_TIME));

        Map<Long, String> reasons = writer.write(List.of(allocation(1, QUIET, ROOM_908, "조용한 방")),
                BATCH, 9L, DEADLINE);

        assertThat(reasons.get(1L)).isEqualTo("고층·엘리베이터 원거리 요청 → 9층 908호, 청소 완료");
    }

    @Test
    @DisplayName("10건씩 나눠 보낸다")
    void splitsIntoChunks() {
        List<Allocation> allocations = new ArrayList<>();
        for (long id = 1; id <= 12; id++) {
            allocations.add(allocation(id, Preference.none(), ROOM_908, null));
        }

        writer.write(allocations, BATCH, 9L, DEADLINE);

        assertThat(calls).hasSize(2);
    }

    @Test
    @DisplayName("보낸 예약을 빠짐없이 한 번씩 돌려준 응답만 받는다")
    void acceptsOnlyExactAnswer() {
        writer.write(List.of(allocation(1, QUIET, ROOM_908, null), allocation(2, QUIET, ROOM_908, null)),
                BATCH, 9L, DEADLINE);
        var accepts = calls.getFirst().accepts();

        assertThat(accepts.test(new Reasons(List.of(new Item(1, "a"), new Item(2, "b"))))).isTrue();
        assertThat(accepts.test(new Reasons(List.of(new Item(1, "a"))))).isFalse();
        assertThat(accepts.test(new Reasons(List.of(new Item(1, "a"), new Item(3, "b"))))).isFalse();
    }

    @DisplayName("이유 문장 검사: 호실 번호, 업그레이드, 80자, 한 줄, 화면 금지어(UI 규칙 3)")
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "고층 요청 → 9층 908호, 청소 완료|false|true",
            "고층 요청 → 9층 907호, 청소 완료|false|false",
            "같은 타입 없음 → SUP 무상 업그레이드 4층 402호|true|true",
            "같은 타입 없음 → 4층 402호|true|false",
            "AI가 고른 9층 908호|false|false",
            "모델 추천 → 9층 908호|false|false",
    })
    void checksSentence(String sentence, boolean upgrade, boolean acceptable) {
        RoomOption room = upgrade ? UPGRADE_402 : ROOM_908;

        assertThat(LlmReasonWriter.isAcceptable(sentence, room)).isEqualTo(acceptable);
    }

    @Test
    @DisplayName("80자를 넘거나 여러 줄이면 받지 않는다")
    void rejectsLongOrMultiline() {
        assertThat(LlmReasonWriter.isAcceptable("9층 908호 " + "가".repeat(80), ROOM_908)).isFalse();
        assertThat(LlmReasonWriter.isAcceptable("고층 요청\n9층 908호", ROOM_908)).isFalse();
        assertThat(LlmReasonWriter.isAcceptable("", ROOM_908)).isFalse();
        assertThat(LlmReasonWriter.isAcceptable(null, ROOM_908)).isFalse();
    }

    private static LlmResult<Reasons> ok(Item... items) {
        return LlmResult.of(new Reasons(List.of(items)), false);
    }

    private static Allocation allocation(long id, Preference preference, RoomOption room, String request) {
        ArrivalRequest arrival = new ArrivalRequest(id, "R-" + id, 100 + id, 1, 1, ARRIVAL.toLocalDate(),
                ARRIVAL.toLocalDate().plusDays(1), 2, null, ARRIVAL, request, null, false, 0);
        return new Allocation(arrival, preference, RoomScorer.score(arrival, preference, room), List.of());
    }
}
