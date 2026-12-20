package com.ssafy.hotelpms.ai.llm.service;

import com.ssafy.hotelpms.ai.llm.config.AiProperties;
import com.ssafy.hotelpms.ai.llm.domain.ContactMasker;
import com.ssafy.hotelpms.ai.llm.dto.CallRecord;
import com.ssafy.hotelpms.ai.llm.dto.LlmResult;
import com.ssafy.hotelpms.ai.llm.dto.LlmResult.Outcome;
import com.ssafy.hotelpms.ai.llm.dto.StructuredCall;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.openai.OpenAiChatModel.ResponseFormat;
import org.springframework.ai.openai.OpenAiChatModel.ResponseFormat.Type;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

// LLM 호출을 한 곳으로 모음(FR-AI-04). 모든 AI 기능은 이 관문으로만 LLM을 부름
// 순서: 키 확인 → 연락처 가리기 → 요청당 토큰 → 캐시 → (하루 상한 → 호출 → 기록 → 형식·내용 검사) 최대 2번
// DB 트랜잭션 밖에서 부름(OTA·LLM HTTP 호출 규칙). 기록은 별도 트랜잭션
@Slf4j
@Service
public class LlmGateway {

    static final String NOT_SET = "not-set";
    private static final int MAX_ATTEMPTS = 2;
    // 남은 시간이 이보다 짧으면 부르지 않음. 응답이 올 가능성이 낮고 전체 시간만 씀
    private static final Duration MIN_ATTEMPT_TIME = Duration.ofSeconds(3);
    private static final int MAX_INPUT_SUMMARY = 4000;
    private static final int MAX_OUTPUT = 8000;
    private static final int MAX_ERROR = 500;

    private final ChatModel chatModel;
    private final AiCallLogService aiCallLogService;
    private final LlmResponseCache cache;
    private final AiProperties properties;
    private final Clock llmClock;
    private final boolean enabled;

    public LlmGateway(ChatModel chatModel, AiCallLogService aiCallLogService, LlmResponseCache cache,
            AiProperties properties, Clock llmClock, @Value("${spring.ai.openai.api-key:}") String apiKey) {
        this.chatModel = chatModel;
        this.aiCallLogService = aiCallLogService;
        this.cache = cache;
        this.properties = properties;
        this.llmClock = llmClock;
        this.enabled = apiKey != null && !apiKey.isBlank() && !NOT_SET.equals(apiKey);
    }

    public <T> LlmResult<T> structured(StructuredCall<T> call) {
        if (!enabled) {
            return LlmResult.fail(Outcome.DISABLED);
        }
        String user = ContactMasker.mask(call.user());
        String model = properties.models().light();
        BeanOutputConverter<T> converter = new BeanOutputConverter<>(call.type());

        // 요청당 토큰 = 입력 추정 + 출력 상한. 한국어는 글자 하나를 토큰 하나로 넉넉히 봄
        int estimated = call.system().length() + user.length() + converter.getJsonSchema().length()
                + call.maxOutputTokens();
        if (estimated > properties.maxTokensPerRequest()) {
            log.warn("LLM 요청이 토큰 상한을 넘어 부르지 않음: feature={}, estimated={}", call.feature(), estimated);
            return LlmResult.fail(Outcome.TOO_LARGE);
        }

        String cacheKey = String.join("\u0000", call.feature(), model, call.system(), user);
        Optional<String> cached = cache.get(cacheKey);
        if (cached.isPresent()) {
            T value = converter.convert(cached.get());
            record(new CallRecord(call.feature(), model, summarize(user), cached.get(), null, 0,
                    null, null, true, true, null, call.batchId(), call.requestedBy()));
            return LlmResult.of(value, true);
        }

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            Duration timeout = timeoutFor(call.deadline());
            if (timeout == null) {
                return LlmResult.fail(attempt == 1 ? Outcome.NO_TIME : Outcome.FAILED);
            }
            if (aiCallLogService.countToday() >= properties.dailyCallLimit()) {
                log.warn("LLM 하루 호출 상한을 넘어 부르지 않음: feature={}", call.feature());
                return LlmResult.fail(Outcome.LIMIT_EXCEEDED);
            }
            Optional<T> value = attempt(call, user, model, converter, timeout, cacheKey);
            if (value.isPresent()) {
                return LlmResult.of(value.get(), false);
            }
        }
        return LlmResult.fail(Outcome.FAILED);
    }

    // 한 번 부르고 기록. 오류·시간 초과·형식 오류면 빈 값(다시 보낼지는 부른 쪽이 정함)
    private <T> Optional<T> attempt(StructuredCall<T> call, String user, String model,
            BeanOutputConverter<T> converter, Duration timeout, String cacheKey) {
        boolean reasoning = AiProperties.isReasoningModel(model);
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(model)
                // 추론형은 temperature 0을 거부(400)하고 추론 강도를 받음. 나머지는 같은 입력에 같은 답이 나오게 0
                .temperature(reasoning ? null : 0.0)
                .reasoningEffort(reasoning ? properties.reasoningEffort() : null)
                .maxCompletionTokens(call.maxOutputTokens())
                // 엄격 모드: Spring AI가 만든 스키마(모든 칸 required, additionalProperties false)를 그대로 받음
                // 12/20 GMS(gpt-4.1-mini)에서 확인. 형식은 아래에서 한 번 더 검사
                .responseFormat(ResponseFormat.builder()
                        .type(Type.JSON_SCHEMA)
                        .jsonSchema(converter.getJsonSchema())
                        .strict(true)
                        .build())
                .timeout(timeout)
                .build();
        Prompt prompt = new Prompt(List.of(new SystemMessage(call.system()), new UserMessage(user)), options);

        Instant started = llmClock.instant();
        ChatResponse response;
        try {
            response = chatModel.call(prompt);
        } catch (RuntimeException e) {
            int latency = elapsed(started);
            log.warn("LLM 호출 실패: feature={}, latencyMs={}, error={}", call.feature(), latency, e.toString());
            record(new CallRecord(call.feature(), model, summarize(user), null, null, latency,
                    null, null, false, false, truncate(e.toString(), MAX_ERROR), call.batchId(),
                    call.requestedBy()));
            return Optional.empty();
        }
        int latency = elapsed(started);

        String output = textOf(response);
        Usage usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
        Integer promptTokens = usage == null ? null : usage.getPromptTokens();
        Integer completionTokens = usage == null ? null : usage.getCompletionTokens();

        T value = null;
        String error = null;
        if (output == null || output.isBlank()) {
            error = "FORMAT: 빈 응답";
        } else {
            try {
                value = converter.convert(output);
                if (value == null) {
                    error = "FORMAT: null";
                } else if (call.accepts() != null && !call.accepts().test(value)) {
                    error = "FORMAT: 내용 검사 실패";
                    value = null;
                }
            } catch (RuntimeException e) {
                error = truncate("FORMAT: " + e.getMessage(), MAX_ERROR);
            }
        }
        record(new CallRecord(call.feature(), model, summarize(user), truncate(output, MAX_OUTPUT),
                null, latency, promptTokens, completionTokens, error == null, false, error, call.batchId(),
                call.requestedBy()));
        if (error != null) {
            log.warn("LLM 응답 형식 오류: feature={}, error={}", call.feature(), error);
            return Optional.empty();
        }
        cache.put(cacheKey, output);
        return Optional.of(value);
    }

    // 기록을 남기지 못해도 이미 나간 호출의 결과는 돌려줌. 기록 실패로 제안 만들기 전체가 실패하지 않게
    private void record(CallRecord record) {
        try {
            aiCallLogService.record(record);
        } catch (RuntimeException e) {
            log.error("LLM 호출 기록 실패: feature={}, success={}, cached={}", record.feature(), record.success(),
                    record.cached(), e);
        }
    }

    // 호출 한 번의 시간 제한 = min(light-timeout, 마감까지 남은 시간). 남은 시간이 짧으면 null
    private Duration timeoutFor(Instant deadline) {
        Duration timeout = properties.lightTimeout();
        if (deadline == null) {
            return timeout;
        }
        Duration remaining = Duration.between(llmClock.instant(), deadline);
        if (remaining.compareTo(MIN_ATTEMPT_TIME) < 0) {
            return null;
        }
        return remaining.compareTo(timeout) < 0 ? remaining : timeout;
    }

    private int elapsed(Instant started) {
        return (int) Duration.between(started, llmClock.instant()).toMillis();
    }

    private static String textOf(ChatResponse response) {
        Generation result = response == null ? null : response.getResult();
        return result == null || result.getOutput() == null ? null : result.getOutput().getText();
    }

    private static String summarize(String user) {
        return truncate(user, MAX_INPUT_SUMMARY);
    }

    private static String truncate(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        return text.substring(0, max);
    }
}
