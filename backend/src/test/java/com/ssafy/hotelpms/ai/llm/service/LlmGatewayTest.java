package com.ssafy.hotelpms.ai.llm.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.hotelpms.ai.llm.config.AiProperties;
import com.ssafy.hotelpms.ai.llm.config.LlmConfig;
import com.ssafy.hotelpms.ai.llm.dto.CallRecord;
import com.ssafy.hotelpms.ai.llm.dto.LlmResult;
import com.ssafy.hotelpms.ai.llm.dto.LlmResult.Outcome;
import com.ssafy.hotelpms.ai.llm.dto.StructuredCall;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.responses.OpenAiResponsesChatOptions;

// 실제 LLM을 부르지 않는다. ChatModel은 고정 응답, 시계는 손으로 움직임
class LlmGatewayTest {

    private static final String SYSTEM = "예약 요청을 태그로 바꾼다.";
    private static final String OK_JSON = "{\"text\":\"고층\"}";

    ChatModel chatModel;
    AiCallLogService aiCallLogService;
    MutableClock clock;
    AiProperties properties;
    LlmGateway gateway;
    List<CallRecord> records;
    long todayCount;

    record Answer(String text) {
    }

    @BeforeEach
    void setUp() {
        chatModel = mock(ChatModel.class);
        aiCallLogService = mock(AiCallLogService.class);
        clock = new MutableClock(Instant.parse("2026-12-20T05:00:00Z"));
        properties = new AiProperties(300, 4000, 5, Duration.ofMinutes(5), Duration.ofSeconds(12),
                new AiProperties.Models("gpt-4.1-mini", "gpt-4.1", "gpt-4.1"), "none", "none", Duration.ofSeconds(30),
                Duration.ofHours(2));
        records = new ArrayList<>();
        todayCount = 0;
        doAnswer(invocation -> {
            CallRecord record = invocation.getArgument(0);
            records.add(record);
            if (!record.cached()) {
                todayCount++;
            }
            return null;
        }).when(aiCallLogService).record(any());
        when(aiCallLogService.countToday()).thenAnswer(invocation -> todayCount);
        gateway = gatewayWithKey("test-key");
    }

    @Test
    @DisplayName("키가 없으면 LLM을 부르지 않고 기록도 남기지 않는다")
    void disabledWithoutKey() {
        gateway = gatewayWithKey("not-set");

        LlmResult<Answer> result = gateway.structured(call("고층 부탁"));

        assertThat(result.outcome()).isEqualTo(Outcome.DISABLED);
        assertThat(result.isPresent()).isFalse();
        verify(chatModel, never()).call(any(Prompt.class));
        assertThat(records).isEmpty();
    }

    @Test
    @DisplayName("성공하면 값을 돌려주고 모델·토큰·시간을 기록한다. 옵션은 light 모델, 출력 상한, 시간 제한 12초")
    void success() {
        respond(OK_JSON);
        UUID batchId = UUID.randomUUID();

        LlmResult<Answer> result = gateway.structured(new StructuredCall<>("AI-1", SYSTEM, "고층 부탁", Answer.class,
                500, batchId, 7L, null, null));

        assertThat(result.outcome()).isEqualTo(Outcome.OK);
        assertThat(result.value().text()).isEqualTo("고층");
        assertThat(records).singleElement().satisfies(record -> {
            assertThat(record.feature()).isEqualTo("AI-1");
            assertThat(record.model()).isEqualTo("gpt-4.1-mini");
            assertThat(record.inputSummary()).isEqualTo("고층 부탁");
            assertThat(record.output()).isEqualTo(OK_JSON);
            assertThat(record.promptTokens()).isEqualTo(120);
            assertThat(record.completionTokens()).isEqualTo(8);
            assertThat(record.success()).isTrue();
            assertThat(record.cached()).isFalse();
            assertThat(record.batchId()).isEqualTo(batchId);
            assertThat(record.createdBy()).isEqualTo(7L);
        });
        OpenAiResponsesChatOptions options = (OpenAiResponsesChatOptions) lastPrompt().getOptions();
        assertThat(options.getModel()).isEqualTo("gpt-4.1-mini");
        assertThat(options.getMaxOutputTokens()).isEqualTo(500);
        assertThat(options.getTimeout()).isEqualTo(Duration.ofSeconds(12));
        assertThat(options.getResponseFormat().getJsonSchema()).contains("text");
        assertThat(options.getResponseFormat().getStrict()).isTrue();
        assertThat(options.getTemperature()).isEqualTo(0.0);
        assertThat(options.getReasoningEffort()).isNull();
    }

    @Test
    @DisplayName("추론형 모델(gpt-5 이후, o 계열)에는 temperature를 보내지 않고 추론 강도를 보낸다")
    void reasoningModelOptions() {
        properties = new AiProperties(300, 4000, 5, Duration.ofMinutes(5), Duration.ofSeconds(12),
                new AiProperties.Models("gpt-6.1-sol", "gpt-6.1-sol", "gpt-6.1-sol"), "low", "low", Duration.ofSeconds(30),
                Duration.ofHours(2));
        gateway = gatewayWithKey("test-key");
        respond(OK_JSON);

        gateway.structured(call("고층"));

        OpenAiResponsesChatOptions options = (OpenAiResponsesChatOptions) lastPrompt().getOptions();
        assertThat(options.getModel()).isEqualTo("gpt-6.1-sol");
        assertThat(options.getTemperature()).isNull();
        assertThat(options.getReasoningEffort()).isEqualTo("low");
        assertThat(AiProperties.isReasoningModel("gpt-6.1-sol")).isTrue();
        assertThat(AiProperties.isReasoningModel("gpt-10")).isTrue();
        assertThat(AiProperties.isReasoningModel("o4-mini")).isTrue();
        assertThat(AiProperties.isReasoningModel("gpt-4.1-mini")).isFalse();
        assertThat(AiProperties.isReasoningModel("gpt-4o")).isFalse();
        assertThat(AiProperties.isReasoningModel(null)).isFalse();
    }

    @Test
    @DisplayName("호출 기록을 남기지 못해도 이미 받은 응답은 돌려준다")
    void survivesLogFailure() {
        respond(OK_JSON);
        doAnswer(invocation -> {
            throw new IllegalStateException("DB down");
        }).when(aiCallLogService).record(any());

        LlmResult<Answer> result = gateway.structured(call("코너"));

        assertThat(result.outcome()).isEqualTo(Outcome.OK);
        assertThat(result.value().text()).isEqualTo("고층");
    }

    @Test
    @DisplayName("보내기 전에 연락처를 가리고, 호출 기록에도 가린 값만 남긴다(BR-12)")
    void masksContacts() {
        respond(OK_JSON);

        gateway.structured(call("늦으면 010-1234-5678로 연락, 메일 kim@example.com"));

        assertThat(lastPrompt().getUserMessage().getText()).isEqualTo("늦으면 [연락처]로 연락, 메일 [연락처]");
        assertThat(records.getFirst().inputSummary()).isEqualTo("늦으면 [연락처]로 연락, 메일 [연락처]");
    }

    @Test
    @DisplayName("같은 입력은 5분 동안 캐시로 답하고 cached = true로 기록한다. 상한에는 세지 않는다")
    void cachesForFiveMinutes() {
        respond(OK_JSON);

        gateway.structured(call("조용한 방"));
        clock.advance(Duration.ofMinutes(4));
        LlmResult<Answer> second = gateway.structured(call("조용한 방"));

        assertThat(second.outcome()).isEqualTo(Outcome.CACHED);
        assertThat(second.value().text()).isEqualTo("고층");
        verify(chatModel, times(1)).call(any(Prompt.class));
        assertThat(records).extracting(CallRecord::cached).containsExactly(false, true);
        assertThat(todayCount).isEqualTo(1);

        clock.advance(Duration.ofMinutes(1).plusSeconds(1));
        LlmResult<Answer> third = gateway.structured(call("조용한 방"));

        assertThat(third.outcome()).isEqualTo(Outcome.OK);
        verify(chatModel, times(2)).call(any(Prompt.class));
    }

    @Test
    @DisplayName("연락처를 가린 뒤 같은 입력이면 같은 캐시를 쓴다")
    void cacheKeyIsMaskedInput() {
        respond(OK_JSON);

        gateway.structured(call("연락 010-1111-2222"));
        LlmResult<Answer> second = gateway.structured(call("연락 010-3333-4444"));

        assertThat(second.outcome()).isEqualTo(Outcome.CACHED);
    }

    @Test
    @DisplayName("형식이 틀리면 1회 다시 요청하고, 두 호출을 모두 기록한다")
    void retriesOnceOnFormatError() {
        respond("고층이요", OK_JSON);

        LlmResult<Answer> result = gateway.structured(call("높은 층"));

        assertThat(result.outcome()).isEqualTo(Outcome.OK);
        verify(chatModel, times(2)).call(any(Prompt.class));
        assertThat(records).extracting(CallRecord::success).containsExactly(false, true);
        assertThat(records.getFirst().error()).startsWith("FORMAT");
        assertThat(records.getFirst().output()).isEqualTo("고층이요");
    }

    @Test
    @DisplayName("내용 검사에 걸리면 형식 오류처럼 다시 요청하고, 걸린 응답은 캐시에 넣지 않는다")
    void retriesWhenContentRejected() {
        respond("{\"text\":\"모르는 값\"}", OK_JSON);
        Predicate<Answer> accepts = answer -> answer.text().equals("고층");

        LlmResult<Answer> result = gateway.structured(new StructuredCall<>("AI-1", SYSTEM, "높은 층 부탁",
                Answer.class, 500, null, null, null, accepts));

        assertThat(result.value().text()).isEqualTo("고층");
        assertThat(records.getFirst().error()).isEqualTo("FORMAT: 내용 검사 실패");
    }

    @Test
    @DisplayName("두 번 다 실패하면 FAILED. 오류도 호출로 기록하고 상한에 센다")
    void failsAfterTwoErrors() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("503 Service Unavailable"));

        LlmResult<Answer> result = gateway.structured(call("욕조"));

        assertThat(result.outcome()).isEqualTo(Outcome.FAILED);
        assertThat(result.isPresent()).isFalse();
        assertThat(records).hasSize(2).allSatisfy(record -> {
            assertThat(record.success()).isFalse();
            assertThat(record.error()).contains("503");
        });
        assertThat(todayCount).isEqualTo(2);
    }

    @Test
    @DisplayName("하루 상한에 닿았으면 LLM을 부르지 않는다")
    void stopsAtDailyLimit() {
        todayCount = 300;

        LlmResult<Answer> result = gateway.structured(call("코너 방"));

        assertThat(result.outcome()).isEqualTo(Outcome.LIMIT_EXCEEDED);
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    @DisplayName("첫 호출로 상한에 닿으면 다시 보내지 않는다")
    void noRetryPastDailyLimit() {
        todayCount = 299;
        respond("틀린 형식");

        LlmResult<Answer> result = gateway.structured(call("코너 방"));

        assertThat(result.outcome()).isEqualTo(Outcome.LIMIT_EXCEEDED);
        verify(chatModel, times(1)).call(any(Prompt.class));
    }

    @Test
    @DisplayName("상한에 닿아도 캐시 응답은 준다")
    void cacheServedPastLimit() {
        respond(OK_JSON);
        gateway.structured(call("시티뷰"));
        todayCount = 300;

        assertThat(gateway.structured(call("시티뷰")).outcome()).isEqualTo(Outcome.CACHED);
    }

    @Test
    @DisplayName("요청당 토큰 상한(입력 추정 + 출력 상한 4,000)을 넘으면 부르지 않는다")
    void rejectsTooLarge() {
        LlmResult<Answer> result = gateway.structured(new StructuredCall<>("AI-1", SYSTEM, "가".repeat(3000),
                Answer.class, 1000, null, null, null, null));

        assertThat(result.outcome()).isEqualTo(Outcome.TOO_LARGE);
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    @DisplayName("마감까지 남은 시간이 12초보다 짧으면 그만큼만 기다린다")
    void timeoutFollowsDeadline() {
        respond(OK_JSON);

        gateway.structured(withDeadline(clock.instant().plusSeconds(5)));

        assertThat(((OpenAiResponsesChatOptions) lastPrompt().getOptions()).getTimeout()).isEqualTo(Duration.ofSeconds(5));
    }

    @Test
    @DisplayName("마감까지 3초도 안 남았으면 부르지 않는다")
    void noTimeLeft() {
        LlmResult<Answer> result = gateway.structured(withDeadline(clock.instant().plusSeconds(2)));

        assertThat(result.outcome()).isEqualTo(Outcome.NO_TIME);
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    @DisplayName("첫 호출에서 시간을 다 쓰면 다시 보내지 않고 FAILED")
    void noRetryWithoutTime() {
        when(chatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            clock.advance(Duration.ofSeconds(9));
            throw new IllegalStateException("timeout");
        });

        LlmResult<Answer> result = gateway.structured(withDeadline(clock.instant().plusSeconds(10)));

        assertThat(result.outcome()).isEqualTo(Outcome.FAILED);
        verify(chatModel, times(1)).call(any(Prompt.class));
        assertThat(records.getFirst().latencyMs()).isEqualTo(9000);
    }

    private LlmGateway gatewayWithKey(String apiKey) {
        return new LlmGateway(chatModel, aiCallLogService, new LlmResponseCache(properties, clock), properties, clock,
                apiKey);
    }

    private StructuredCall<Answer> call(String user) {
        return new StructuredCall<>("AI-1", SYSTEM, user, Answer.class, 500, null, null, null, null);
    }

    private StructuredCall<Answer> withDeadline(Instant deadline) {
        return new StructuredCall<>("AI-1", SYSTEM, "고층 부탁 " + deadline, Answer.class, 500, null, null,
                deadline, null);
    }

    private void respond(String first, String... rest) {
        ChatResponse[] others = new ChatResponse[rest.length];
        for (int i = 0; i < rest.length; i++) {
            others[i] = response(rest[i]);
        }
        when(chatModel.call(any(Prompt.class))).thenReturn(response(first), others);
    }

    private static ChatResponse response(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))),
                ChatResponseMetadata.builder().usage(new DefaultUsage(120, 8)).build());
    }

    private Prompt lastPrompt() {
        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, atLeastOnce()).call(captor.capture());
        return captor.getValue();
    }

    static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return LlmConfig.SEOUL;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
