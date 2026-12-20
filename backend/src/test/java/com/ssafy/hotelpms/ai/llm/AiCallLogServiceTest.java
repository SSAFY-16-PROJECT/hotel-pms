package com.ssafy.hotelpms.ai.llm;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.ai.llm.dto.CallRecord;
import com.ssafy.hotelpms.ai.llm.service.AiCallLogService;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AiCallLogServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 20);

    @Autowired
    AiCallLogService aiCallLogService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM ai_call_log");
    }

    @Test
    @DisplayName("호출 기록에 가린 입력·출력·토큰·batch를 그대로 남긴다")
    void recordsCall() {
        UUID batchId = UUID.randomUUID();
        aiCallLogService.record(new CallRecord("AI-1", "gpt-4.1-mini", "고층 [연락처]", "{\"items\":[]}", null,
                812, 120, 30, true, false, null, batchId, null));

        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM ai_call_log");
        assertThat(row.get("feature")).isEqualTo("AI-1");
        assertThat(row.get("model")).isEqualTo("gpt-4.1-mini");
        assertThat(row.get("input_summary")).isEqualTo("고층 [연락처]");
        assertThat(row.get("latency_ms")).isEqualTo(812);
        assertThat(row.get("prompt_tokens")).isEqualTo(120);
        assertThat(row.get("completion_tokens")).isEqualTo(30);
        assertThat(row.get("success")).isEqualTo(true);
        assertThat(row.get("cached")).isEqualTo(false);
        assertThat(row.get("batch_id")).isEqualTo(batchId);
        assertThat(row.get("created_at")).isNotNull();
    }

    @Test
    @DisplayName("부른 쪽 트랜잭션이 롤백돼도 호출 기록은 남는다")
    void survivesCallerRollback() {
        transactionTemplate.executeWithoutResult(status -> {
            aiCallLogService.record(failed());
            status.setRollbackOnly();
        });

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ai_call_log", Long.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("하루 호출 수는 서울 자정 기준이고, 캐시 응답은 세지 않고 실패는 센다")
    void countsSeoulDay() {
        insertAt("2026-12-19T23:59:59+09:00", true, false);
        insertAt("2026-12-20T00:00:00+09:00", true, false);
        insertAt("2026-12-20T15:00:00+09:00", false, false);
        insertAt("2026-12-20T15:00:01+09:00", true, true);
        insertAt("2026-12-20T23:59:59+09:00", true, false);
        insertAt("2026-12-21T00:00:00+09:00", true, false);
        // UTC로 12/20 15:30 = 서울 12/21 00:30 → 다음 날
        insertAt("2026-12-20T15:30:00Z", true, false);

        assertThat(aiCallLogService.countOn(DAY)).isEqualTo(3);
    }

    private CallRecord failed() {
        return new CallRecord("AI-1", "gpt-4.1-mini", "입력", null, null, 12000, null, null, false, false,
                "timeout", null, null);
    }

    private void insertAt(String createdAt, boolean success, boolean cached) {
        jdbcTemplate.update("""
                INSERT INTO ai_call_log (feature, model, success, cached, created_at)
                VALUES ('AI-1', 'gpt-4.1-mini', ?, ?, ?)
                """, success, cached, OffsetDateTime.parse(createdAt));
    }
}
