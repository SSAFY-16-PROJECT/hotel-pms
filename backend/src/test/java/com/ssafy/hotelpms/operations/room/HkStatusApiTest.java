package com.ssafy.hotelpms.operations.room;

import static com.ssafy.hotelpms.operations.housekeeping.HousekeepingTestData.STD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.operations.housekeeping.HousekeepingTestData;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// OP-51 청소 상태 변경. 영업일 12/4
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HkStatusApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    HousekeepingTestData data;
    MockHttpSession admin;
    long adminId;
    long park;

    @BeforeEach
    void setUp() {
        data = new HousekeepingTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("hk-status-admin", Role.ADMIN);
        adminId = data.user("hk-status-admin", "hk-status-admin", Role.ADMIN);
        park = data.user("hk-status-park", "박미숙", Role.HOUSEKEEPING);
    }

    @Test
    @DisplayName("점검 완료: CLEAN → INSPECTED, 작업은 그대로. 감사 로그 STATUS_CHANGE에 전후 청소 상태")
    void inspect() throws Exception {
        long room = data.room("5101", STD, "CLEAN");

        change(room, "INSPECTED", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomId").value(room))
                .andExpect(jsonPath("$.data.roomNo").value("5101"))
                .andExpect(jsonPath("$.data.hkStatus").value("INSPECTED"))
                .andExpect(jsonPath("$.data.task").doesNotExist());

        assertThat(hkStatus(room)).isEqualTo("INSPECTED");
        Map<String, Object> audit = lastAudit(room);
        assertThat(audit.get("actor_id")).isEqualTo(adminId);
        assertThat(audit.get("before")).isEqualTo("{\"hkStatus\": \"CLEAN\"}");
        assertThat(audit.get("after")).isEqualTo("{\"hkStatus\": \"INSPECTED\"}");
    }

    @Test
    @DisplayName("점검 반려: CLEAN → DIRTY는 사유 필수, 사유는 감사 로그에만. 끝난 작업은 그대로")
    void reject_needsReason() throws Exception {
        long room = data.room("5101", STD, "CLEAN");
        long done = data.task(room, "CHECKOUT", "2026-12-04", "DONE", park);

        change(room, "DIRTY", "  ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[0].field").value("reason"))
                .andExpect(jsonPath("$.data[0].message").value("반려 사유를 입력하십시오"));
        assertThat(hkStatus(room)).isEqualTo("CLEAN");

        change(room, "DIRTY", "욕실 물기 남음").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hkStatus").value("DIRTY"))
                .andExpect(jsonPath("$.data.task").doesNotExist());
        assertThat(lastAudit(room).get("reason")).isEqualTo("욕실 물기 남음");
        assertThat(taskStatus(done)).isEqualTo("DONE");
    }

    @Test
    @DisplayName("청소 시작: 담당자가 있는 작업 하나(퇴실 정비 먼저)를 IN_PROGRESS로, 미배정 작업은 건드리지 않음")
    void start_assignedCheckoutFirst() throws Exception {
        long room = data.room("5101", STD, "DIRTY");
        long stayover = data.task(room, "STAYOVER", "2026-12-04", "ASSIGNED", park);
        long checkout = data.task(room, "CHECKOUT", "2026-12-04", "ASSIGNED", park);

        change(room, "CLEANING", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hkStatus").value("CLEANING"))
                .andExpect(jsonPath("$.data.task.id").value(checkout))
                .andExpect(jsonPath("$.data.task.status").value("IN_PROGRESS"));

        assertThat(taskStatus(checkout)).isEqualTo("IN_PROGRESS");
        assertThat(jdbcTemplate.queryForObject("SELECT started_at IS NOT NULL FROM housekeeping_task WHERE id = ?",
                Boolean.class, checkout)).isTrue();
        assertThat(taskStatus(stayover)).isEqualTo("ASSIGNED");
    }

    @Test
    @DisplayName("청소 시작: 미배정 작업만 있거나 다른 날 작업이면 호실만 바뀜")
    void start_unassignedOnly_roomOnly() throws Exception {
        long room = data.room("5101", STD, "DIRTY");
        long unassigned = data.task(room, "CHECKOUT", "2026-12-04", "UNASSIGNED", null);
        long yesterday = data.task(room, "STAYOVER", "2026-12-03", "ASSIGNED", park);

        change(room, "CLEANING", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hkStatus").value("CLEANING"))
                .andExpect(jsonPath("$.data.task").doesNotExist());
        assertThat(taskStatus(unassigned)).isEqualTo("UNASSIGNED");
        assertThat(taskStatus(yesterday)).isEqualTo("ASSIGNED");
    }

    @Test
    @DisplayName("청소 완료: CLEANING → CLEAN, 진행 중 작업을 DONE으로")
    void finish_inProgressDone() throws Exception {
        long room = data.room("5101", STD, "CLEANING");
        long inProgress = data.task(room, "CHECKOUT", "2026-12-04", "IN_PROGRESS", park);

        change(room, "CLEAN", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hkStatus").value("CLEAN"))
                .andExpect(jsonPath("$.data.task.id").value(inProgress))
                .andExpect(jsonPath("$.data.task.status").value("DONE"));
        assertThat(jdbcTemplate.queryForObject("SELECT done_at IS NOT NULL FROM housekeeping_task WHERE id = ?",
                Boolean.class, inProgress)).isTrue();
    }

    @Test
    @DisplayName("표에 없는 전이는 422 O050: DIRTY → CLEAN, INSPECTED → DIRTY, CLEANING → DIRTY")
    void transition_notAllowed() throws Exception {
        long dirty = data.room("5101", STD, "DIRTY");
        long inspected = data.room("5102", STD, "INSPECTED");
        long cleaning = data.room("5103", STD, "CLEANING");

        change(dirty, "CLEAN", null).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O050"))
                .andExpect(jsonPath("$.message").value("지금 상태에서 바꿀 수 없습니다"));
        change(inspected, "DIRTY", "다시 점검").andExpect(jsonPath("$.code").value("O050"));
        change(cleaning, "DIRTY", "다시 청소").andExpect(jsonPath("$.code").value("O050"));
        assertThat(hkStatus(dirty)).isEqualTo("DIRTY");
    }

    @Test
    @DisplayName("청소 시작인데 그 작업의 담당 직원에게 진행 중 작업이 있으면 422 O051, 아무것도 바뀌지 않음")
    void start_assigneeBusy() throws Exception {
        long busyRoom = data.room("5101", STD, "CLEANING");
        long room = data.room("5102", STD, "DIRTY");
        data.task(busyRoom, "CHECKOUT", "2026-12-04", "IN_PROGRESS", park);
        long assigned = data.task(room, "CHECKOUT", "2026-12-04", "ASSIGNED", park);

        change(room, "CLEANING", null).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O051"))
                .andExpect(jsonPath("$.message").value("진행 중인 청소 작업이 이미 있습니다"));
        assertThat(hkStatus(room)).isEqualTo("DIRTY");
        assertThat(taskStatus(assigned)).isEqualTo("ASSIGNED");
    }

    @Test
    @DisplayName("입력 오류 400, 없는 호실 404, 하우스키핑 403")
    void errors() throws Exception {
        long room = data.room("5101", STD, "DIRTY");

        mockMvc.perform(patch("/api/rooms/{id}/hk-status", room).session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"));
        mockMvc.perform(patch("/api/rooms/{id}/hk-status", room).session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"to\": \"BROKEN\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"));
        change(Long.MAX_VALUE, "CLEANING", null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
        mockMvc.perform(patch("/api/rooms/{id}/hk-status", room)
                        .session(data.login("hk-status-hk", Role.HOUSEKEEPING))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"to\": \"CLEANING\"}"))
                .andExpect(status().isForbidden());
    }

    private ResultActions change(long roomId, String to, String reason) throws Exception {
        String body = reason == null ? "{\"to\": \"%s\"}".formatted(to)
                : "{\"to\": \"%s\", \"reason\": \"%s\"}".formatted(to, reason);
        return mockMvc.perform(patch("/api/rooms/{id}/hk-status", roomId).session(admin)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String hkStatus(long roomId) {
        return jdbcTemplate.queryForObject("SELECT hk_status FROM room WHERE id = ?", String.class, roomId);
    }

    private String taskStatus(long taskId) {
        return jdbcTemplate.queryForObject("SELECT status FROM housekeeping_task WHERE id = ?", String.class, taskId);
    }

    private Map<String, Object> lastAudit(long roomId) {
        return jdbcTemplate.queryForMap("""
                SELECT actor_id, before::text AS before, after::text AS after, reason FROM audit_log
                WHERE target_type = 'ROOM' AND target_id = ? AND action = 'STATUS_CHANGE'
                ORDER BY id DESC LIMIT 1
                """, roomId);
    }
}
