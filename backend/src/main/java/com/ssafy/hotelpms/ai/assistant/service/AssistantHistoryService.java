package com.ssafy.hotelpms.ai.assistant.service;

import com.ssafy.hotelpms.ai.assistant.domain.MemoryEntry;
import com.ssafy.hotelpms.ai.assistant.domain.MemoryType;
import com.ssafy.hotelpms.ai.assistant.dto.AssistantHistoryResponse;
import com.ssafy.hotelpms.ai.assistant.dto.HistoryMessage;
import com.ssafy.hotelpms.ai.assistant.repository.AssistantMemoryRepository;
import com.ssafy.hotelpms.ai.llm.config.LlmConfig;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AssistantHistoryService {

    private final AssistantMemoryRepository memoryRepository;
    private final HotelSettingService hotelSettingService;
    private final Clock llmClock;

    @Transactional
    public AssistantHistoryResponse findHistory(LoginUser user) {
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        memoryRepository.deleteOtherDays(user.id(), businessDate);
        List<HistoryMessage> messages = memoryRepository.findMessages(user.id(), businessDate).stream()
                .map(entry -> new HistoryMessage(entry.type().name(), entry.content(),
                        entry.timestamp().atZone(LlmConfig.SEOUL).toOffsetDateTime()))
                .toList();
        return new AssistantHistoryResponse(businessDate, user.name(), messages);
    }

    @Transactional
    public List<Message> historyFor(long userId, LocalDate businessDate) {
        memoryRepository.deleteOtherDays(userId, businessDate);
        return memoryRepository.findMessages(userId, businessDate).stream()
                .map(AssistantHistoryService::toMessage)
                .toList();
    }

    @Transactional
    public void save(long userId, LocalDate businessDate, String question, String summary) {
        LocalDateTime now = LocalDateTime.now(llmClock);
        memoryRepository.append(userId, businessDate, MemoryType.USER, question, now);
        memoryRepository.append(userId, businessDate, MemoryType.ASSISTANT, summary, now);
    }

    private static Message toMessage(MemoryEntry entry) {
        return entry.type() == MemoryType.USER
                ? new UserMessage(entry.content())
                : new AssistantMessage(entry.content());
    }
}
