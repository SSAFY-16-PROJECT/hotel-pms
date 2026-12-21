package com.ssafy.hotelpms.ai.assistant.service;

import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.domain.FinalAnswer;
import com.ssafy.hotelpms.ai.assistant.dto.AssistantAnswer;
import com.ssafy.hotelpms.ai.assistant.dto.AssistantReplyResponse;
import com.ssafy.hotelpms.ai.assistant.dto.AssistantReplyResponse.Question;
import com.ssafy.hotelpms.ai.assistant.tool.FrontDeskTools;
import com.ssafy.hotelpms.ai.assistant.tool.GuestTools;
import com.ssafy.hotelpms.ai.assistant.tool.ProposalTools;
import com.ssafy.hotelpms.ai.assistant.tool.ReservationTools;
import com.ssafy.hotelpms.ai.assistant.tool.RoomTools;
import com.ssafy.hotelpms.ai.assistant.tool.SalesTools;
import com.ssafy.hotelpms.ai.exception.AiErrorCode;
import com.ssafy.hotelpms.ai.llm.config.AiProperties;
import com.ssafy.hotelpms.ai.llm.domain.ContactMasker;
import com.ssafy.hotelpms.ai.llm.dto.CallRecord;
import com.ssafy.hotelpms.ai.llm.dto.ToolChatCall;
import com.ssafy.hotelpms.ai.llm.dto.ToolChatResult;
import com.ssafy.hotelpms.ai.llm.service.AiCallLogService;
import com.ssafy.hotelpms.ai.llm.service.LlmResponseCache;
import com.ssafy.hotelpms.ai.llm.service.LlmToolGateway;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Service
public class AssistantService {

    static final String FEATURE = "AI-3";
    private static final int HISTORY_CHARS = 1500;
    private static final int MAX_OUTPUT_TOKENS = 600;

    private final LlmToolGateway llmToolGateway;
    private final AssistantHistoryService historyService;
    private final AssistantPrompt prompt;
    private final AnswerComposer answerComposer;
    private final HotelSettingService hotelSettingService;
    private final LlmResponseCache cache;
    private final AiCallLogService aiCallLogService;
    private final AiProperties properties;
    private final Clock llmClock;
    private final JsonMapper jsonMapper;
    private final List<ToolCallback> tools;

    public AssistantService(LlmToolGateway llmToolGateway, AssistantHistoryService historyService,
            AssistantPrompt prompt, AnswerComposer answerComposer, HotelSettingService hotelSettingService,
            LlmResponseCache cache, AiCallLogService aiCallLogService, AiProperties properties, Clock llmClock,
            JsonMapper jsonMapper, RoomTools roomTools, FrontDeskTools frontDeskTools, GuestTools guestTools,
            ReservationTools reservationTools, SalesTools salesTools, ProposalTools proposalTools) {
        this.llmToolGateway = llmToolGateway;
        this.historyService = historyService;
        this.prompt = prompt;
        this.answerComposer = answerComposer;
        this.hotelSettingService = hotelSettingService;
        this.cache = cache;
        this.aiCallLogService = aiCallLogService;
        this.properties = properties;
        this.llmClock = llmClock;
        this.jsonMapper = jsonMapper;
        this.tools = Arrays.asList(ToolCallbacks.from(roomTools, frontDeskTools, guestTools, reservationTools,
                salesTools, proposalTools));
    }

    public AssistantReplyResponse send(LoginUser user, String content) {
        String question = ContactMasker.mask(content.strip());
        OffsetDateTime askedAt = OffsetDateTime.now(llmClock);
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        List<Message> history = recent(historyService.historyFor(user.id(), businessDate));
        String cacheKey = cacheKey(businessDate, question, history);

        Optional<AssistantAnswer> cached = cache.get(cacheKey).map(this::readAnswer);
        AssistantAnswer answer;
        if (cached.isPresent()) {
            answer = withCreatedAt(cached.get(), OffsetDateTime.now(llmClock));
            recordCached(user.id(), question, answer.summary());
        } else {
            answer = ask(user.id(), businessDate, question, history);
            if (answer.proposals().isEmpty()) {
                cache.put(cacheKey, jsonMapper.writeValueAsString(answer));
            }
        }

        historyService.save(user.id(), businessDate, question, answer.summary());
        return new AssistantReplyResponse(new Question(question, user.name(), askedAt), answer);
    }

    private AssistantAnswer ask(long userId, LocalDate businessDate, String question, List<Message> history) {
        AssistantTurn turn = new AssistantTurn(userId, businessDate, UUID.randomUUID());
        ToolChatResult<FinalAnswer> result = llmToolGateway.chat(new ToolChatCall<>(FEATURE,
                prompt.system(businessDate), history, question, tools, Map.of(AssistantTurn.KEY, turn),
                FinalAnswer.class, MAX_OUTPUT_TOKENS, llmClock.instant().plus(properties.assistantTimeout()),
                turn.getBatchId(), userId, () -> !turn.getProposalIds().isEmpty()));

        return switch (result.outcome()) {
            case OK -> {
                FinalAnswer value = result.value();
                if (value.type() == null || value.summary() == null || value.summary().isBlank()) {
                    log.warn("비서 최종 답이 비어 있음: batchId={}", turn.getBatchId());
                    throw new CustomException(AiErrorCode.ASSISTANT_FAILED);
                }
                yield answerComposer.answer(turn, value, OffsetDateTime.now(llmClock));
            }
            case STOPPED -> answerComposer.proposals(turn, OffsetDateTime.now(llmClock));
            case TOOL_LIMIT -> throw new CustomException(AiErrorCode.TOOL_CALL_LIMIT);
            case LIMIT_EXCEEDED -> throw new CustomException(AiErrorCode.DAILY_CALL_LIMIT);
            default -> {
                log.warn("비서 답 실패: outcome={}, batchId={}", result.outcome(), turn.getBatchId());
                throw new CustomException(AiErrorCode.ASSISTANT_FAILED);
            }
        };
    }

    private void recordCached(long userId, String question, String summary) {
        try {
            aiCallLogService.record(new CallRecord(FEATURE, properties.models().assistant(), question, summary,
                    null, 0, null, null, true, true, null, null, userId));
        } catch (RuntimeException e) {
            log.error("비서 캐시 응답 기록 실패", e);
        }
    }

    private static List<Message> recent(List<Message> history) {
        int chars = 0;
        int from = history.size();
        while (from > 0) {
            String text = history.get(from - 1).getText();
            chars += text == null ? 0 : text.length();
            if (chars > HISTORY_CHARS) {
                break;
            }
            from--;
        }
        return history.subList(from, history.size());
    }

    private static String cacheKey(LocalDate businessDate, String question, List<Message> history) {
        String previous = history.stream()
                .map(message -> message.getMessageType() + ":" + message.getText())
                .collect(Collectors.joining("\u0000"));
        return String.join("\u0000", FEATURE, businessDate.toString(), previous, question);
    }

    private AssistantAnswer readAnswer(String json) {
        return jsonMapper.readValue(json, AssistantAnswer.class);
    }

    private static AssistantAnswer withCreatedAt(AssistantAnswer answer, OffsetDateTime createdAt) {
        return new AssistantAnswer(answer.type(), answer.summary(), answer.count(), answer.table(),
                answer.conditions(), answer.links(), answer.proposals(), createdAt);
    }
}
