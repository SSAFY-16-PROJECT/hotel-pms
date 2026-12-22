package com.ssafy.hotelpms.ai.proposal.hkassign.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.hotelpms.ai.llm.dto.LlmResult;
import com.ssafy.hotelpms.ai.llm.dto.LlmResult.Outcome;
import com.ssafy.hotelpms.ai.llm.dto.StructuredCall;
import com.ssafy.hotelpms.ai.llm.prompt.Prompts;
import com.ssafy.hotelpms.ai.llm.service.LlmGateway;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.CleaningJob;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.HkAssignment;
import com.ssafy.hotelpms.ai.proposal.hkassign.service.MemoSummarizer.Item;
import com.ssafy.hotelpms.ai.proposal.hkassign.service.MemoSummarizer.MemoNote;
import com.ssafy.hotelpms.ai.proposal.hkassign.service.MemoSummarizer.Notes;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingPriority;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskType;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class MemoSummarizerTest {

    private static final OffsetDateTime CHECK_IN = OffsetDateTime.parse("2026-12-04T15:00:00+09:00");
    private static final Instant DEADLINE = Instant.parse("2026-12-04T05:00:25Z");
    private static final UUID BATCH = UUID.randomUUID();

    LlmGateway gateway;
    MemoSummarizer summarizer;
    List<StructuredCall<Notes>> calls;
    List<LlmResult<Notes>> answers;

    @BeforeEach
    void setUp() {
        gateway = mock(LlmGateway.class);
        summarizer = new MemoSummarizer(gateway, new Prompts(), JsonMapper.builder().build());
        calls = new ArrayList<>();
        answers = new ArrayList<>();
        when(gateway.structured(any())).thenAnswer(invocation -> {
            calls.add(invocation.getArgument(0));
            return answers.isEmpty() ? LlmResult.fail(Outcome.FAILED) : answers.removeFirst();
        });
    }

    @Test
    @DisplayName("메모가 있는 작업만 작업 번호·메모·초안으로 보내고, 요약과 이유를 받는다")
    void sendsOnlyMemos() {
        answers.add(ok(new Item(1, "어린이 침대 준비", "13:00 도착 예정, 9층 3실 묶음, 어린이 침대 준비")));

        Map<Long, MemoNote> notes = summarize(assignment(1, "어린이 침대 필요", "13:00"),
                assignment(2, null, null), assignment(3, "  ", null));

        assertThat(notes).containsOnlyKeys(1L);
        assertThat(notes.get(1L)).isEqualTo(
                new MemoNote("어린이 침대 준비", "13:00 도착 예정, 9층 3실 묶음, 어린이 침대 준비"));
        assertThat(calls).hasSize(1);
        assertThat(calls.getFirst().feature()).isEqualTo("AI-2");
        assertThat(calls.getFirst().user()).isEqualTo("[{\"taskId\":1,\"memo\":\"어린이 침대 필요\","
                + "\"draft\":\"13:00 도착 예정(얼리 체크인), 9층 3실 묶음\"}]");
    }

    @Test
    @DisplayName("메모가 하나도 없으면 부르지 않는다")
    void noMemoNoCall() {
        assertThat(summarize(assignment(1, null, null))).isEmpty();
        assertThat(calls).isEmpty();
    }

    @Test
    @DisplayName("메모와 초안에 없는 숫자, 빠진 도착 시각, 긴 문장, 화면 금지어는 쓰지 않는다")
    void rejectsUnsafeText() {
        answers.add(ok(new Item(1, "침대 2개 준비", "연박 정비"),
                new Item(2, "창문 확인", "9층 3실 묶음, 창문 확인"),
                new Item(3, "창문 확인", "퇴실 정비, 9층 4실 묶음"),
                new Item(4, "가".repeat(41), "퇴실 정비"),
                new Item(5, "창문 확인", "AI가 고른 퇴실 정비")));

        Map<Long, MemoNote> notes = summarize(assignment(1, "침대 준비", null), assignment(2, "창문 확인", "13:00"),
                assignment(3, "창문 확인", null), assignment(4, "창문 확인", null), assignment(5, "창문 확인", null));

        assertThat(notes).containsOnlyKeys(2L, 3L, 5L);
        assertThat(notes.values()).allSatisfy(note -> assertThat(note).isEqualTo(new MemoNote("창문 확인", null)));
    }

    @Test
    @DisplayName("청소와 관계없는 메모는 요약 없이 끝난 것으로 본다")
    void emptySummary() {
        answers.add(ok(new Item(1, "", "퇴실 정비, 9층 3실 묶음")));

        assertThat(summarize(assignment(1, "리모델링 2025년", null)))
                .containsEntry(1L, new MemoNote(null, "퇴실 정비, 9층 3실 묶음"));
    }

    @Test
    @DisplayName("실패한 묶음만 빠지고 나머지는 쓴다. 한 번에 10건까지 보낸다")
    void failedChunkOnly() {
        List<HkAssignment> assignments = new ArrayList<>();
        for (long id = 1; id <= 11; id++) {
            assignments.add(assignment(id, "창문 확인", null));
        }
        answers.add(LlmResult.fail(Outcome.NO_TIME));
        answers.add(ok(new Item(11, "창문 확인", "퇴실 정비, 창문 확인")));

        assertThat(summarize(assignments.toArray(HkAssignment[]::new))).containsOnlyKeys(11L);
        assertThat(calls).hasSize(2);
    }

    @Test
    @DisplayName("긴 메모 10건도 한 요청의 토큰 상한 4000을 넘지 않는다")
    void staysUnderTokenLimit() {
        List<HkAssignment> assignments = new ArrayList<>();
        for (long id = 1; id <= 10; id++) {
            assignments.add(assignment(id, "가".repeat(500), "13:00"));
        }

        summarize(assignments.toArray(HkAssignment[]::new));

        assertThat(calls).hasSizeGreaterThan(1).allSatisfy(call -> assertThat(call.system().length()
                + call.user().length() + call.maxOutputTokens()).isLessThan(3400));
    }

    @Test
    @DisplayName("보낸 작업을 빠짐없이 한 번씩 돌려준 응답만 받는다")
    void acceptsOnlyExactAnswer() {
        summarize(assignment(1, "a", null), assignment(2, "b", null));
        var accepts = calls.getFirst().accepts();

        assertThat(accepts.test(new Notes(List.of(new Item(1, "", ""), new Item(2, "", ""))))).isTrue();
        assertThat(accepts.test(new Notes(List.of(new Item(1, "", ""))))).isFalse();
        assertThat(accepts.test(new Notes(List.of(new Item(1, "", ""), new Item(3, "", ""))))).isFalse();
        assertThat(accepts.test(new Notes(null))).isFalse();
    }

    private Map<Long, MemoNote> summarize(HkAssignment... assignments) {
        return summarizer.summarize(List.of(assignments), BATCH, 9L, DEADLINE);
    }

    private static LlmResult<Notes> ok(Item... items) {
        return LlmResult.of(new Notes(List.of(items)), false);
    }

    private static HkAssignment assignment(long taskId, String memo, String arrival) {
        OffsetDateTime arrivalAt = arrival == null ? null
                : OffsetDateTime.parse("2026-12-04T" + arrival + ":00+09:00");
        CleaningJob job = new CleaningJob(taskId, 0, taskId, "90" + taskId, 9, HousekeepingTaskType.CHECKOUT,
                HousekeepingPriority.of(HousekeepingTaskType.CHECKOUT, arrivalAt, CHECK_IN), memo);
        return new HkAssignment(job, 1, "직원", 1, 3);
    }
}
