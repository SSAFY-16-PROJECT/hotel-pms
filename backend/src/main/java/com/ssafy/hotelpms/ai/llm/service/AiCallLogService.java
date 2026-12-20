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

// 호출 기록(FR-AI-05)과 하루 호출 수(FR-AI-08)
@Service
@RequiredArgsConstructor
public class AiCallLogService {

    private final AiCallLogRepository aiCallLogRepository;
    private final Clock llmClock;

    // 부른 쪽 트랜잭션이 롤백돼도 호출 기록은 남김
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(CallRecord record) {
        aiCallLogRepository.save(AiCallLog.of(record, OffsetDateTime.now(llmClock)));
    }

    // 오늘(서울 날짜) 실제로 나간 호출 수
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
