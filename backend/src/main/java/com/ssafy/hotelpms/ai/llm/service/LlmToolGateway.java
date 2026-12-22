package com.ssafy.hotelpms.ai.llm.service;

import com.ssafy.hotelpms.ai.llm.config.AiProperties;
import com.ssafy.hotelpms.ai.llm.dto.CallRecord;
import com.ssafy.hotelpms.ai.llm.dto.ToolChatCall;
import com.ssafy.hotelpms.ai.llm.dto.ToolChatResult;
import com.ssafy.hotelpms.ai.llm.dto.ToolChatResult.Outcome;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.openai.OpenAiChatModel.ResponseFormat;
import org.springframework.ai.openai.OpenAiChatModel.ResponseFormat.Type;
import org.springframework.ai.openai.responses.OpenAiResponsesChatOptions;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

// DB 트랜잭션 밖에서 부름
@Slf4j
@Service
public class LlmToolGateway {

    private static final int MAX_ATTEMPTS = 2;
    private static final Duration MIN_ATTEMPT_TIME = Duration.ofSeconds(3);
    private static final Duration PRIMARY_TIMEOUT = Duration.ofSeconds(10);
    private static final int MAX_INPUT_SUMMARY = 4000;
    private static final int MAX_OUTPUT = 8000;
    private static final int MAX_ERROR = 500;

    private final ChatModel chatModel;
    private final ToolCallingManager toolCallingManager;
    private final AiCallLogService aiCallLogService;
    private final AiProperties properties;
    private final Clock llmClock;
    private final JsonMapper jsonMapper;
    private final boolean enabled;

    public LlmToolGateway(ChatModel chatModel, ToolCallingManager toolCallingManager,
            AiCallLogService aiCallLogService, AiProperties properties, Clock llmClock, JsonMapper jsonMapper,
            @Value("${spring.ai.openai.api-key:}") String apiKey) {
        this.chatModel = chatModel;
        this.toolCallingManager = toolCallingManager;
        this.aiCallLogService = aiCallLogService;
        this.properties = properties;
        this.llmClock = llmClock;
        this.jsonMapper = jsonMapper;
        this.enabled = apiKey != null && !apiKey.isBlank() && !LlmGateway.NOT_SET.equals(apiKey);
    }

    public <T> ToolChatResult<T> chat(ToolChatCall<T> call) {
        if (!enabled) {
            return ToolChatResult.end(Outcome.DISABLED, 0);
        }
        BeanOutputConverter<T> converter = new BeanOutputConverter<>(call.outputType());
        List<Message> messages = messagesOf(call);

        int estimated = textLength(messages) + converter.getJsonSchema().length() + call.maxOutputTokens();
        if (estimated > properties.maxTokensPerRequest()) {
            log.warn("비서 요청이 토큰 상한을 넘어 부르지 않음: estimated={}", estimated);
            return ToolChatResult.end(Outcome.TOO_LARGE, 0);
        }
        log.info("비서 요청 크기: text={}, toolDefinitions={}", estimated, toolDefinitionLength(call, converter));

        int toolCalls = 0;
        boolean formatRetried = false;
        boolean fallback = false;
        while (true) {
            Attempt attempt = callModel(call, converter, messages, fallback);
            if (attempt.stop() != null) {
                return ToolChatResult.end(attempt.stop(), toolCalls);
            }
            fallback = attempt.fallback();
            AssistantMessage output = attempt.response().getResult().getOutput();

            if (!output.hasToolCalls()) {
                T value = convert(converter, output.getText());
                if (value != null) {
                    return ToolChatResult.ok(value, toolCalls);
                }
                if (formatRetried) {
                    return ToolChatResult.end(Outcome.FAILED, toolCalls);
                }
                formatRetried = true;
                fallback = true;
                continue;
            }

            int requested = output.getToolCalls().size();
            if (toolCalls + requested > properties.maxToolCallsPerQuestion()) {
                log.warn("비서 도구 호출 상한을 넘어 멈춤: done={}, requested={}", toolCalls, requested);
                return ToolChatResult.end(Outcome.TOOL_LIMIT, toolCalls);
            }
            ToolExecutionResult executed;
            try {
                executed = toolCallingManager.executeToolCalls(attempt.prompt(), attempt.response());
            } catch (RuntimeException e) {
                log.warn("비서 도구 실행 실패: error={}", e.toString());
                return ToolChatResult.end(Outcome.FAILED, toolCalls);
            }
            toolCalls += requested;
            if (executed.returnDirect() || call.stopAfterTools() != null && call.stopAfterTools().getAsBoolean()) {
                return ToolChatResult.end(Outcome.STOPPED, toolCalls);
            }
            messages = executed.conversationHistory();
        }
    }

    private static <T> T convert(BeanOutputConverter<T> converter, String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            int start = text.indexOf('{');
            boolean prefixed = start > 0 && text.stripTrailing().endsWith("}");
            return converter.convert(prefixed ? text.substring(start) : text);
        } catch (RuntimeException e) {
            log.warn("비서 최종 답 형식 오류: error={}", e.toString());
            return null;
        }
    }

    private Attempt callModel(ToolChatCall<?> call, BeanOutputConverter<?> converter, List<Message> messages,
            boolean fallback) {
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            Duration remaining = Duration.between(llmClock.instant(), call.deadline());
            if (remaining.compareTo(MIN_ATTEMPT_TIME) < 0) {
                return Attempt.stop(Outcome.NO_TIME);
            }
            if (aiCallLogService.countToday() >= properties.dailyCallLimit()) {
                log.warn("LLM 하루 호출 상한을 넘어 부르지 않음: feature={}", call.feature());
                return Attempt.stop(Outcome.LIMIT_EXCEEDED);
            }
            Prompt prompt = new Prompt(messages, optionsOf(call, converter, remaining, fallback));
            ChatResponse response = send(call, prompt);
            if (response != null) {
                return new Attempt(prompt, response, fallback, null);
            }
            fallback = true;
        }
        return Attempt.stop(Outcome.FAILED);
    }

    private ChatResponse send(ToolChatCall<?> call, Prompt prompt) {
        String model = prompt.getOptions().getModel();
        Instant started = llmClock.instant();
        ChatResponse response;
        try {
            response = chatModel.call(prompt);
        } catch (RuntimeException e) {
            int latency = elapsed(started);
            log.warn("LLM 호출 실패: feature={}, latencyMs={}, error={}", call.feature(), latency, e.toString());
            record(new CallRecord(call.feature(), model, truncate(call.user(), MAX_INPUT_SUMMARY), null, null,
                    latency, null, null, false, false, truncate(e.toString(), MAX_ERROR), call.batchId(),
                    call.requestedBy()));
            return null;
        }
        int latency = elapsed(started);

        AssistantMessage output = response == null || response.getResult() == null
                ? null : response.getResult().getOutput();
        String text = output == null ? null : output.getText();
        boolean hasToolCalls = output != null && output.hasToolCalls();
        boolean empty = !hasToolCalls && (text == null || text.isBlank());
        Usage usage = response == null || response.getMetadata() == null ? null : response.getMetadata().getUsage();
        log.info("비서 모델 호출: batchId={}, model={}, promptTokens={}, cachedTokens={}, completionTokens={}",
                call.batchId(), model, usage == null ? null : usage.getPromptTokens(),
                usage == null ? null : usage.getCacheReadInputTokens(),
                usage == null ? null : usage.getCompletionTokens());

        record(new CallRecord(call.feature(), model, truncate(call.user(), MAX_INPUT_SUMMARY),
                truncate(text, MAX_OUTPUT), hasToolCalls ? toolCallsJson(output) : null, latency,
                usage == null ? null : usage.getPromptTokens(), usage == null ? null : usage.getCompletionTokens(),
                !empty, false, empty ? "FORMAT: 빈 응답" : null, call.batchId(), call.requestedBy()));
        return empty ? null : response;
    }

    private String toolCallsJson(AssistantMessage output) {
        List<Map<String, String>> calls = output.getToolCalls().stream()
                .map(toolCall -> Map.of("name", toolCall.name(),
                        "arguments", Objects.requireNonNullElse(toolCall.arguments(), "")))
                .toList();
        return jsonMapper.writeValueAsString(calls);
    }

    private void record(CallRecord record) {
        try {
            aiCallLogService.record(record);
        } catch (RuntimeException e) {
            log.error("LLM 호출 기록 실패: feature={}, success={}", record.feature(), record.success(), e);
        }
    }

    private int elapsed(Instant started) {
        return (int) Duration.between(started, llmClock.instant()).toMillis();
    }

    private static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max);
    }

    private record Attempt(Prompt prompt, ChatResponse response, boolean fallback, Outcome stop) {

        static Attempt stop(Outcome outcome) {
            return new Attempt(null, null, false, outcome);
        }
    }

    private static List<Message> messagesOf(ToolChatCall<?> call) {
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(call.system()));
        messages.addAll(call.history());
        messages.add(new UserMessage(call.user()));
        return messages;
    }

    private OpenAiResponsesChatOptions optionsOf(ToolChatCall<?> call, BeanOutputConverter<?> converter,
            Duration remaining, boolean fallback) {
        AiProperties.Models models = properties.models();
        String model = fallback ? models.assistantFallback() : models.assistant();
        String effort = fallback ? properties.reasoningEffort() : properties.assistantReasoningEffort();
        boolean reasoning = AiProperties.isReasoningModel(model);
        boolean limited = !fallback && !models.assistant().equals(models.assistantFallback())
                && remaining.compareTo(PRIMARY_TIMEOUT) > 0;
        return OpenAiResponsesChatOptions.builder()
                .model(model)
                .temperature(reasoning ? null : 0.0)
                .reasoningEffort(reasoning ? effort : null)
                .maxOutputTokens(call.maxOutputTokens())
                .toolCallbacks(call.toolCallbacks())
                .toolContext(call.toolContext())
                .responseFormat(ResponseFormat.builder()
                        .type(Type.JSON_SCHEMA)
                        .jsonSchema(converter.getJsonSchema())
                        .strict(true)
                        .build())
                .timeout(limited ? PRIMARY_TIMEOUT : remaining)
                .build();
    }

    private int toolDefinitionLength(ToolChatCall<?> call, BeanOutputConverter<?> converter) {
        return toolCallingManager.resolveToolDefinitions(optionsOf(call, converter, properties.assistantTimeout(), false))
                .stream()
                .mapToInt(definition -> length(definition))
                .sum();
    }

    private static int length(ToolDefinition definition) {
        return definition.name().length() + definition.description().length() + definition.inputSchema().length();
    }

    private static int textLength(List<Message> messages) {
        return messages.stream()
                .map(Message::getText)
                .mapToInt(text -> text == null ? 0 : text.length())
                .sum();
    }
}
