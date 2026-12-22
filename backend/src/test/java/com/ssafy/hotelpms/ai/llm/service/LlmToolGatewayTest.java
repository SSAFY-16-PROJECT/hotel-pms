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
import com.ssafy.hotelpms.ai.llm.dto.CallRecord;
import com.ssafy.hotelpms.ai.llm.dto.ToolChatCall;
import com.ssafy.hotelpms.ai.llm.dto.ToolChatResult;
import com.ssafy.hotelpms.ai.llm.dto.ToolChatResult.Outcome;
import com.ssafy.hotelpms.ai.llm.service.LlmGatewayTest.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.AssistantMessage.ToolCall;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.responses.OpenAiResponsesChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import tools.jackson.databind.json.JsonMapper;

class LlmToolGatewayTest {

    private static final String SYSTEM = "호텔 운영 질문에 도구로 답한다.";
    private static final String QUESTION = "9층 청소 상태 어때?";
    private static final String ANSWER_JSON = "{\"type\":\"ANSWER\",\"summary\":\"9층은 1실이 청소 완료입니다.\"}";

    record Answer(String type, String summary) {
    }

    static class TestTools {

        final AtomicInteger roomCalls = new AtomicInteger();
        final AtomicInteger proposeCalls = new AtomicInteger();

        @Tool(description = "층의 호실 청소 상태")
        public String rooms(@ToolParam(description = "층") int floor) {
            roomCalls.incrementAndGet();
            return "floor " + floor + ": 901 CLEAN";
        }

        @Tool(description = "항상 실패하는 조회")
        public String broken() {
            throw new IllegalStateException("호실을 찾을 수 없습니다");
        }

        @Tool(description = "제안 만들기", returnDirect = true)
        public String propose() {
            proposeCalls.incrementAndGet();
            return "proposal 1";
        }
    }

    ChatModel chatModel;
    AiCallLogService aiCallLogService;
    MutableClock clock;
    AiProperties properties;
    TestTools tools;
    List<CallRecord> records;
    long todayCount;
    LlmToolGateway gateway;

    @BeforeEach
    void setUp() {
        chatModel = mock(ChatModel.class);
        aiCallLogService = mock(AiCallLogService.class);
        clock = new MutableClock(Instant.parse("2026-12-21T03:00:00Z"));
        properties = properties("gpt-4.1");
        tools = new TestTools();
        records = new ArrayList<>();
        todayCount = 0;
        doAnswer(invocation -> {
            records.add(invocation.getArgument(0));
            todayCount++;
            return null;
        }).when(aiCallLogService).record(any());
        when(aiCallLogService.countToday()).thenAnswer(invocation -> todayCount);
        gateway = gatewayWithKey("test-key");
    }

    @Test
    @DisplayName("도구 없이 바로 답하면 OK와 값을 돌려주고 한 번 기록한다. 옵션은 assistant 모델, 도구, JSON 스키마, 남은 시간")
    void answerWithoutTools() {
        respond(answer(ANSWER_JSON));
        UUID batchId = UUID.randomUUID();

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, batchId));

        assertThat(result.outcome()).isEqualTo(Outcome.OK);
        assertThat(result.value()).isEqualTo(new Answer("ANSWER", "9층은 1실이 청소 완료입니다."));
        assertThat(result.toolCallCount()).isZero();
        assertThat(records).singleElement().satisfies(record -> {
            assertThat(record.feature()).isEqualTo("AI-3");
            assertThat(record.model()).isEqualTo("gpt-4.1");
            assertThat(record.inputSummary()).isEqualTo(QUESTION);
            assertThat(record.output()).isEqualTo(ANSWER_JSON);
            assertThat(record.toolCalls()).isNull();
            assertThat(record.success()).isTrue();
            assertThat(record.promptTokens()).isEqualTo(300);
            assertThat(record.batchId()).isEqualTo(batchId);
            assertThat(record.createdBy()).isEqualTo(7L);
        });
        OpenAiResponsesChatOptions options = (OpenAiResponsesChatOptions) prompts().getFirst().getOptions();
        assertThat(options.getModel()).isEqualTo("gpt-4.1");
        assertThat(options.getToolCallbacks()).hasSize(3);
        assertThat(options.getResponseFormat().getJsonSchema()).contains("summary");
        assertThat(options.getResponseFormat().getStrict()).isTrue();
        assertThat(options.getTimeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(options.getTemperature()).isEqualTo(0.0);
        assertThat(options.getReasoningEffort()).isNull();
    }

    @Test
    @DisplayName("도구를 요청하면 실행하고 결과를 붙여 다시 부른다. 호출마다 기록하고 요청한 도구를 남긴다")
    void runsToolThenAnswers() {
        respond(toolCalls(toolCall("rooms", "{\"floor\":9}")), answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.OK);
        assertThat(result.toolCallCount()).isEqualTo(1);
        assertThat(tools.roomCalls).hasValue(1);
        assertThat(records).hasSize(2);
        assertThat(records.getFirst().toolCalls()).contains("rooms").contains("floor");
        List<Message> second = prompts().get(1).getInstructions();
        assertThat(second.getLast()).isInstanceOf(ToolResponseMessage.class);
        assertThat(((ToolResponseMessage) second.getLast()).getResponses().getFirst().responseData())
                .contains("901 CLEAN");
        assertThat(second).anySatisfy(message -> assertThat(message).isInstanceOf(UserMessage.class));
    }

    @Test
    @DisplayName("한 응답에 도구 두 개를 요청하면 둘 다 실행하고 두 번으로 센다")
    void runsParallelToolCalls() {
        respond(toolCalls(toolCall("rooms", "{\"floor\":9}"), toolCall("rooms", "{\"floor\":8}")),
                answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.OK);
        assertThat(result.toolCallCount()).isEqualTo(2);
        assertThat(tools.roomCalls).hasValue(2);
    }

    @Test
    @DisplayName("누적 도구 요청이 5개를 넘으려 하면 실행하지 않고 TOOL_LIMIT")
    void stopsAtToolLimit() {
        respond(toolCalls(toolCall("rooms", "{\"floor\":1}"), toolCall("rooms", "{\"floor\":2}"),
                        toolCall("rooms", "{\"floor\":3}")),
                toolCalls(toolCall("rooms", "{\"floor\":4}"), toolCall("rooms", "{\"floor\":5}")),
                toolCalls(toolCall("rooms", "{\"floor\":6}")),
                answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.TOOL_LIMIT);
        assertThat(result.toolCallCount()).isEqualTo(5);
        assertThat(tools.roomCalls).hasValue(5);
        verify(chatModel, times(3)).call(any(Prompt.class));
    }

    @Test
    @DisplayName("하루 상한에 닿았으면 LLM을 부르지 않고 LIMIT_EXCEEDED")
    void limitBeforeFirstCall() {
        todayCount = 300;

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.LIMIT_EXCEEDED);
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    @DisplayName("도구 실행 뒤 상한에 닿으면 다음 호출 전에 LIMIT_EXCEEDED")
    void limitBetweenCalls() {
        todayCount = 299;
        respond(toolCalls(toolCall("rooms", "{\"floor\":9}")), answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.LIMIT_EXCEEDED);
        assertThat(result.toolCallCount()).isEqualTo(1);
        verify(chatModel, times(1)).call(any(Prompt.class));
    }

    @Test
    @DisplayName("호출 예외는 한 번 다시 보내고, 두 호출 모두 기록한다")
    void retriesOnceAfterError() {
        when(chatModel.call(any(Prompt.class)))
                .thenThrow(new IllegalStateException("502"))
                .thenReturn(answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.OK);
        assertThat(records).extracting(CallRecord::success).containsExactly(false, true);
        assertThat(records.getFirst().error()).contains("502");
    }

    @Test
    @DisplayName("두 번 연속 예외면 FAILED")
    void failsAfterTwoErrors() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("502"));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.FAILED);
        assertThat(records).extracting(CallRecord::success).containsExactly(false, false);
    }

    @Test
    @DisplayName("최종 답 형식이 틀리면 한 번 다시 부른다")
    void retriesOnceOnFormatError() {
        respond(answer("형식 아님"), answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.OK);
        verify(chatModel, times(2)).call(any(Prompt.class));
    }

    @Test
    @DisplayName("최종 답 형식이 두 번 틀리면 FAILED")
    void failsAfterTwoFormatErrors() {
        respond(answer("형식 아님"), answer("또 아님"), answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.FAILED);
        verify(chatModel, times(2)).call(any(Prompt.class));
    }

    @Test
    @DisplayName("마감까지 3초가 안 남으면 부르지 않고 NO_TIME")
    void noTimeLeft() {
        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null, clock.instant().plusSeconds(2)));

        assertThat(result.outcome()).isEqualTo(Outcome.NO_TIME);
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    @DisplayName("도구 실행 중 시간을 다 쓰면 다음 호출 전에 NO_TIME")
    void noTimeAfterTool() {
        when(chatModel.call(any(Prompt.class))).thenAnswer(invocation -> {
            clock.advance(Duration.ofSeconds(28));
            return toolCalls(toolCall("rooms", "{\"floor\":9}"));
        });

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.NO_TIME);
        assertThat(records.getFirst().latencyMs()).isEqualTo(28000);
    }

    @Test
    @DisplayName("키가 없으면 부르지 않고 기록도 남기지 않는다")
    void disabledWithoutKey() {
        gateway = gatewayWithKey("not-set");

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.DISABLED);
        verify(chatModel, never()).call(any(Prompt.class));
        assertThat(records).isEmpty();
    }

    @Test
    @DisplayName("요청 글이 토큰 상한을 넘으면 부르지 않고 TOO_LARGE")
    void tooLarge() {
        ToolChatResult<Answer> result = gateway.chat(call("가".repeat(4000), null));

        assertThat(result.outcome()).isEqualTo(Outcome.TOO_LARGE);
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    @DisplayName("멈춤 조건이 참이 되면 도구 실행 뒤 LLM을 다시 부르지 않고 STOPPED")
    void stopsWhenConditionHolds() {
        respond(toolCalls(toolCall("rooms", "{\"floor\":9}")), answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(stopping(() -> tools.roomCalls.get() > 0));

        assertThat(result.outcome()).isEqualTo(Outcome.STOPPED);
        assertThat(result.toolCallCount()).isEqualTo(1);
        verify(chatModel, times(1)).call(any(Prompt.class));
    }

    @Test
    @DisplayName("멈춤 조건이 거짓이면 도구 결과를 붙여 계속 부른다")
    void continuesWhenConditionFails() {
        respond(toolCalls(toolCall("broken", "{}")), answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(stopping(() -> false));

        assertThat(result.outcome()).isEqualTo(Outcome.OK);
        verify(chatModel, times(2)).call(any(Prompt.class));
    }

    @Test
    @DisplayName("returnDirect 도구를 실행하면 LLM을 다시 부르지 않고 STOPPED")
    void returnsDirectAfterProposalTool() {
        respond(toolCalls(toolCall("propose", "{}")), answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.STOPPED);
        assertThat(result.value()).isNull();
        assertThat(result.toolCallCount()).isEqualTo(1);
        assertThat(tools.proposeCalls).hasValue(1);
        verify(chatModel, times(1)).call(any(Prompt.class));
    }

    @Test
    @DisplayName("도구가 예외를 던지면 그 메시지를 결과로 넘기고 반복을 이어 간다")
    void toolErrorGoesBackToModel() {
        respond(toolCalls(toolCall("broken", "{}")), answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.OK);
        ToolResponseMessage toolResult = (ToolResponseMessage) prompts().get(1).getInstructions().getLast();
        assertThat(toolResult.getResponses().getFirst().responseData()).contains("호실을 찾을 수 없습니다");
    }

    @Test
    @DisplayName("없는 도구를 요청하면 FAILED")
    void unknownToolFails() {
        respond(toolCalls(toolCall("deleteEverything", "{}")), answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.FAILED);
        verify(chatModel, times(1)).call(any(Prompt.class));
    }

    @Test
    @DisplayName("추론형 모델(gpt-5 이후, o 계열)에는 temperature를 보내지 않고 추론 강도를 보낸다")
    void reasoningModelOptions() {
        properties = properties("gpt-6.1-sol");
        gateway = gatewayWithKey("test-key");
        respond(answer(ANSWER_JSON));

        gateway.chat(call(QUESTION, null));

        OpenAiResponsesChatOptions options = (OpenAiResponsesChatOptions) prompts().getFirst().getOptions();
        assertThat(options.getModel()).isEqualTo("gpt-6.1-sol");
        assertThat(options.getTemperature()).isNull();
        assertThat(options.getReasoningEffort()).isEqualTo("low");
    }

    @Test
    @DisplayName("작은 모델이 실패하면 큰 모델로 다시 부르고, 남은 호출도 큰 모델로 한다")
    void fallsBackOnError() {
        useLunaWithSolFallback();
        when(chatModel.call(any(Prompt.class)))
                .thenThrow(new IllegalStateException("500"))
                .thenReturn(toolCalls(toolCall("rooms", "{\"floor\":9}")), answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.OK);
        assertThat(tools.roomCalls).hasValue(1);
        assertThat(records).extracting(CallRecord::model)
                .containsExactly("gpt-6-luna", "gpt-6.1-sol", "gpt-6.1-sol");
        assertThat(records).extracting(CallRecord::success).containsExactly(false, true, true);
        assertThat(options()).extracting(OpenAiResponsesChatOptions::getReasoningEffort)
                .containsExactly("none", "low", "low");
        assertThat(options()).extracting(OpenAiResponsesChatOptions::getTimeout)
                .containsExactly(Duration.ofSeconds(10), Duration.ofSeconds(30), Duration.ofSeconds(30));
    }

    @Test
    @DisplayName("작은 모델의 최종 답 형식이 틀리면 큰 모델로 다시 부른다. 도구는 다시 실행하지 않는다")
    void fallsBackOnFormatError() {
        useLunaWithSolFallback();
        respond(toolCalls(toolCall("rooms", "{\"floor\":9}")), answer("형식 아님"), answer(ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.outcome()).isEqualTo(Outcome.OK);
        assertThat(tools.roomCalls).hasValue(1);
        assertThat(records).extracting(CallRecord::model)
                .containsExactly("gpt-6-luna", "gpt-6-luna", "gpt-6.1-sol");
    }

    @Test
    @DisplayName("JSON 앞에 문장이 붙은 답은 JSON만 읽고 큰 모델을 부르지 않는다")
    void readsJsonAfterText() {
        useLunaWithSolFallback();
        respond(answer("1001호를 언제까지 막을까요?" + ANSWER_JSON));

        ToolChatResult<Answer> result = gateway.chat(call(QUESTION, null));

        assertThat(result.value()).isEqualTo(new Answer("ANSWER", "9층은 1실이 청소 완료입니다."));
        assertThat(records).extracting(CallRecord::model).containsExactly("gpt-6-luna");
    }

    @Test
    @DisplayName("작은 모델이 답하면 큰 모델을 부르지 않는다")
    void staysOnPrimary() {
        useLunaWithSolFallback();
        respond(toolCalls(toolCall("rooms", "{\"floor\":9}")), answer(ANSWER_JSON));

        gateway.chat(call(QUESTION, null));

        assertThat(records).extracting(CallRecord::model).containsExactly("gpt-6-luna", "gpt-6-luna");
    }

    private void useLunaWithSolFallback() {
        properties = new AiProperties(300, 4000, 5, Duration.ofMinutes(5), Duration.ofSeconds(12),
                new AiProperties.Models("gpt-6.1-sol", "gpt-6-luna", "gpt-6.1-sol"), "low", "none",
                Duration.ofSeconds(30), Duration.ofHours(2));
        gateway = gatewayWithKey("test-key");
    }

    private List<OpenAiResponsesChatOptions> options() {
        return prompts().stream().map(prompt -> (OpenAiResponsesChatOptions) prompt.getOptions()).toList();
    }

    private static AiProperties properties(String assistantModel) {
        return new AiProperties(300, 4000, 5, Duration.ofMinutes(5), Duration.ofSeconds(12),
                new AiProperties.Models("gpt-4.1-mini", assistantModel, assistantModel), "low", "low",
                Duration.ofSeconds(30), Duration.ofHours(2));
    }

    private LlmToolGateway gatewayWithKey(String apiKey) {
        return new LlmToolGateway(chatModel, ToolCallingManager.builder().build(), aiCallLogService, properties,
                clock, JsonMapper.builder().build(), apiKey);
    }

    private ToolChatCall<Answer> call(String user, UUID batchId) {
        return call(user, batchId, clock.instant().plusSeconds(30));
    }

    private ToolChatCall<Answer> stopping(BooleanSupplier stop) {
        return new ToolChatCall<>("AI-3", SYSTEM, List.of(), QUESTION, Arrays.asList(ToolCallbacks.from(tools)),
                Map.of(), Answer.class, 500, clock.instant().plusSeconds(30), null, 7L, stop);
    }

    private ToolChatCall<Answer> call(String user, UUID batchId, Instant deadline) {
        return new ToolChatCall<>("AI-3", SYSTEM, List.of(), user, Arrays.asList(ToolCallbacks.from(tools)),
                Map.of(), Answer.class, 500, deadline, batchId, 7L, null);
    }

    private void respond(ChatResponse first, ChatResponse... rest) {
        when(chatModel.call(any(Prompt.class))).thenReturn(first, rest);
    }

    private static ChatResponse answer(String text) {
        return response(new AssistantMessage(text));
    }

    private static ChatResponse toolCalls(ToolCall... calls) {
        return response(AssistantMessage.builder().content("").toolCalls(List.of(calls)).build());
    }

    private static ToolCall toolCall(String name, String arguments) {
        return new ToolCall("call-" + name + "-" + arguments.hashCode(), "function", name, arguments);
    }

    private static ChatResponse response(AssistantMessage message) {
        return new ChatResponse(List.of(new Generation(message)),
                ChatResponseMetadata.builder().usage(new DefaultUsage(300, 20)).build());
    }

    private List<Prompt> prompts() {
        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, atLeastOnce()).call(captor.capture());
        return captor.getAllValues();
    }
}
