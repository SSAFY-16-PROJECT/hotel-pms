package com.ssafy.hotelpms.ai.llm.service;

import com.ssafy.hotelpms.ai.llm.config.LlmConfig;
import com.ssafy.hotelpms.ai.llm.domain.AiCallLog;
import com.ssafy.hotelpms.ai.llm.dto.CallRecord;
import com.ssafy.hotelpms.ai.llm.repository.AiCallLogRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AiCallLogService {

    private final AiCallLogRepository aiCallLogRepository;
    private final Clock llmClock;

    // 부른 쪽이 롤백돼도 기록은 남김
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(CallRecord record) {
        aiCallLogRepository.save(AiCallLog.of(record, OffsetDateTime.now(llmClock)));
    }

    @Transactional(readOnly = true)
    public long countToday() {
        return countOn(LocalDate.now(llmClock));
    }

    @Transactional(readOnly = true)
    public long countOn(LocalDate seoulDate) {
        OffsetDateTime from = seoulDate.atStartOfDay(LlmConfig.SEOUL).toOffsetDateTime();
        OffsetDateTime to = seoulDate.plusDays(1).atStartOfDay(LlmConfig.SEOUL).toOffsetDateTime();
        return aiCallLogRepository.countCalls(from, to);
    }
}
