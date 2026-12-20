package com.ssafy.hotelpms.ai.llm.repository;

import com.ssafy.hotelpms.ai.llm.domain.AiCallLog;
import java.time.OffsetDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AiCallLogRepository extends JpaRepository<AiCallLog, Long> {

    // 하루 상한에 세는 호출: 실제로 LLM에 나간 것(성공·실패)만, 캐시 응답은 빼고(FR-AI-08)
    @Query("""
            SELECT count(log) FROM AiCallLog log
            WHERE log.cached = false AND log.createdAt >= :from AND log.createdAt < :to
            """)
    long countCalls(@Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);
}
