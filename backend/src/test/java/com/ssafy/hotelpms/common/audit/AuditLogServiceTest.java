package com.ssafy.hotelpms.common.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.audit.domain.ActorType;
import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AuditLogServiceTest {

    @Autowired
    AuditLogService auditLogService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void storesMaskedContactsOnly() {
        long targetId = 1001;
        Map<String, Object> before = Map.of(
                "guest", Map.of("name", "홍길동", "phone", "01012345678", "email", "hong@example.com"),
                "companions", List.of(Map.of("contactPhone", "010-9876-5432")));
        Map<String, Object> after = Map.of("guest", Map.of("phone", "01055556666"), "adults", 2);

        auditLogService.record(new AuditEntry(AuditActor.ota(), AuditAction.UPDATE,
                "guest", targetId, before, after, null));

        Map<String, Object> row = jdbcTemplate.queryForMap("""
                SELECT before ->> 'guest' AS before_guest,
                       before -> 'companions' -> 0 ->> 'contactPhone' AS companion_phone,
                       after -> 'guest' ->> 'phone' AS after_phone,
                       after ->> 'adults' AS adults
                FROM audit_log WHERE target_type = 'guest' AND target_id = ?
                """, targetId);
        assertThat((String) row.get("before_guest"))
                .contains("010-****-5678", "ho***@example.com", "홍길동")
                .doesNotContain("01012345678", "hong@example.com");
        assertThat(row.get("companion_phone")).isEqualTo("010-****-5432");
        assertThat(row.get("after_phone")).isEqualTo("010-****-6666");
        assertThat(row.get("adults")).isEqualTo("2");
    }

    @Test
    void storesActorAndReason() {
        long userId = jdbcTemplate.queryForObject("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES ('audit-admin', 'hash', '감사 확인', 'ADMIN', true)
                RETURNING id
                """, Long.class);
        long targetId = 1002;

        auditLogService.record(new AuditEntry(AuditActor.user(userId), AuditAction.APPROVE,
                "reservation", targetId, Map.of("status", "CONFIRMED"), Map.of("status", "CANCELLED"), "제안 31"));
        auditLogService.record(new AuditEntry(AuditActor.ai(), AuditAction.CREATE,
                "ai_proposal", targetId, null, null, null));

        Map<String, Object> userRow = jdbcTemplate.queryForMap(
                "SELECT actor_type, actor_id, action, reason, created_at FROM audit_log WHERE target_type = 'reservation' AND target_id = ?",
                targetId);
        assertThat(userRow.get("actor_type")).isEqualTo("USER");
        assertThat(userRow.get("actor_id")).isEqualTo(userId);
        assertThat(userRow.get("action")).isEqualTo("APPROVE");
        assertThat(userRow.get("reason")).isEqualTo("제안 31");
        assertThat(userRow.get("created_at")).isNotNull();

        Map<String, Object> aiRow = jdbcTemplate.queryForMap(
                "SELECT actor_type, actor_id, before FROM audit_log WHERE target_type = 'ai_proposal' AND target_id = ?",
                targetId);
        assertThat(aiRow.get("actor_type")).isEqualTo("AI");
        assertThat(aiRow.get("actor_id")).isNull();
        assertThat(aiRow.get("before")).isNull();
    }

    @Test
    void storedRowsCannotChange() {
        long targetId = 1003;
        auditLogService.record(new AuditEntry(AuditActor.ota(), AuditAction.CREATE,
                "reservation", targetId, null, Map.of("status", "CONFIRMED"), null));

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE audit_log SET reason = 'x' WHERE target_id = ?", targetId))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbcTemplate.update(
                "DELETE FROM audit_log WHERE target_id = ?", targetId))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void actorIdMustMatchActorType() {
        assertThatThrownBy(() -> new AuditActor(ActorType.USER, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AuditActor(ActorType.OTA, 1L))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
