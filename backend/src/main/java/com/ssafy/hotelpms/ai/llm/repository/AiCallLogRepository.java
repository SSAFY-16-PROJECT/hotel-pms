package com.ssafy.hotelpms.ai.llm.repository;

import com.ssafy.hotelpms.ai.llm.domain.AiCallLog;
import java.time.OffsetDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AiCallLogRepository extends JpaRepository<AiCallLog, Long> {

    @Query("""
            SELECT count(log) FROM AiCallLog log
            WHERE log.cached = false AND log.createdAt >= :from AND log.createdAt < :to
            """)
    long countCalls(@Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to);
}
