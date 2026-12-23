package com.ssafy.hotelpms.ai.proposal;

import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.STD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.ai.proposal.ProposalTestData.Proposal;
import com.ssafy.hotelpms.common.auth.domain.Role;
import java.util.List;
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

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HkAssignApproveApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    ProposalTestData data;
    MockHttpSession admin;
    long adminId;
    long hk1;
    long hk2;

    @BeforeEach
    void setUp() {
        data = new ProposalTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("proposal-admin", Role.ADMIN);
        adminId = data.user("proposal-admin", Role.ADMIN);
        hk1 = data.user("proposal-hk1", Role.HOUSEKEEPING);
        hk2 = data.user("proposal-hk2", Role.HOUSEKEEPING);
        jdbcTemplate.update("UPDATE app_user SET active = true WHERE id IN (?, ?)", hk1, hk2);
    }

    @Test
    @DisplayName("승인: 담당·순서·제안 번호가 작업에 남고, 감사 로그는 승인한 관리자와 제안 번호로 남음")
    void approve_assignsTask() throws Exception {
        long task = task("6201", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        long proposalId = proposal(task, hk1);

        approve(proposalId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPLIED"))
                .andExpect(jsonPath("$.data.applyResult").value("6201호 청소를 proposal-hk1에게 배정했습니다"));

        Map<String, Object> row = row(task);
        assertThat(row).containsEntry("status", "ASSIGNED").containsEntry("assignee_id", hk1)
                .containsEntry("ai_proposal_id", proposalId).containsEntry("seq", 1);
        Map<String, Object> audit = jdbcTemplate.queryForMap("""
                SELECT actor_id, reason FROM audit_log
                WHERE target_type = 'HOUSEKEEPING_TASK' AND target_id = ? ORDER BY id DESC LIMIT 1
                """, task);
        assertThat(audit).containsEntry("actor_id", adminId).containsEntry("reason", "제안 #" + proposalId);
    }

    @Test
    @DisplayName("곧 손님이 올 방은 진행 중인 작업 다음, 시작 전 연박 정비 앞에 들어감")
    void approve_urgentGoesBeforeWaitingStayovers() throws Exception {
        long done = task("6201", "CLEAN", "STAYOVER", "DONE", hk1, 1);
        long inProgress = task("6202", "CLEANING", "STAYOVER", "IN_PROGRESS", hk1, 2);
        long first = task("6203", "DIRTY", "STAYOVER", "ASSIGNED", hk1, 3);
        long second = task("6204", "DIRTY", "STAYOVER", "ASSIGNED", hk1, 4);
        long urgent = task("6205", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        arrival("6205");

        approve(proposal(urgent, hk1), null).andExpect(status().isOk());

        assertThat(waiting(hk1)).containsExactly(urgent, first, second);
        assertThat(row(urgent)).containsEntry("seq", 3);
        assertThat(row(first)).containsEntry("seq", 4);
        assertThat(row(second)).containsEntry("seq", 5);
        assertThat(row(done)).containsEntry("seq", 1);
        assertThat(row(inProgress)).containsEntry("seq", 2);
    }

    @Test
    @DisplayName("급하지 않은 작업은 맨 뒤에 붙고, 관리자가 정한 순서와 번호는 그대로")
    void approve_keepsManagerOrder() throws Exception {
        long later = task("6203", "DIRTY", "CHECKOUT", "ASSIGNED", hk1, 9);
        long sooner = task("6204", "DIRTY", "CHECKOUT", "ASSIGNED", hk1, 5);
        long stayover = task("6205", "DIRTY", "STAYOVER", "UNASSIGNED", null, null);

        approve(proposal(stayover, hk1), null).andExpect(status().isOk());

        assertThat(waiting(hk1)).containsExactly(sooner, later, stayover);
        assertThat(row(sooner)).containsEntry("seq", 5).containsEntry("version", 0);
        assertThat(row(later)).containsEntry("seq", 9).containsEntry("version", 0);
        assertThat(row(stayover)).containsEntry("seq", 10);
    }

    @Test
    @DisplayName("담당자를 바꿔 승인하면 새 담당자의 목록에서 순서를 다시 계산")
    void approve_changedAssignee() throws Exception {
        long waiting = task("6203", "DIRTY", "STAYOVER", "ASSIGNED", hk2, 1);
        long checkout = task("6204", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);

        approve(proposal(checkout, hk1), "{\"assigneeId\": " + hk2 + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.modified").value(true));

        assertThat(waiting(hk1)).isEmpty();
        assertThat(waiting(hk2)).containsExactly(checkout, waiting);
    }

    @Test
    @DisplayName("담당자를 바꿔 승인해도 다음 제안은 승인 전 화면 순서의 바로 다음 행")
    void approve_changedAssignee_nextFollowsScreen() throws Exception {
        long first = proposal(task("6201", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null), hk1);
        long second = proposal(task("6202", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null), hk1);
        long last = proposal(task("6203", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null), hk2);

        approve(first, "{\"assigneeId\": " + hk2 + "}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nextProposalId").value(second));
        approve(last, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nextProposalId").value(second));
        approve(second, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nextProposalId").doesNotExist());
    }

    @Test
    @DisplayName("여러 건 승인: 순서 번호가 겹치지 않고 도착, 퇴실, 연박 순")
    void approveAll_ordersByUrgency() throws Exception {
        long stayover = task("6201", "DIRTY", "STAYOVER", "UNASSIGNED", null, null);
        long checkout = task("6202", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        long urgent = task("6203", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        arrival("6203");
        List<Long> ids = List.of(proposal(stayover, hk1), proposal(checkout, hk1), proposal(urgent, hk1));

        mockMvc.perform(post("/api/proposals/approve").session(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": " + ids + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appliedCount").value(3));

        assertThat(waiting(hk1)).containsExactly(urgent, checkout, stayover);
        assertThat(jdbcTemplate.queryForList(
                "SELECT DISTINCT seq FROM housekeeping_task WHERE assignee_id = ?", Integer.class, hk1)).hasSize(3);
    }

    @Test
    @DisplayName("제안 뒤에 방이 청소되었거나 고장·사용 안 함이면 APPLY_FAILED, 작업은 미배정 그대로")
    void approve_roomNoLongerNeedsCleaning() throws Exception {
        long clean = task("6201", "CLEAN", "CHECKOUT", "UNASSIGNED", null, null);
        long broken = task("6202", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        data.outOfOrder(roomId("6202"), "2026-12-04", "2026-12-05");
        long inactive = task("6203", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        jdbcTemplate.update("UPDATE room SET active = false WHERE room_no = '6203'");

        expectFailed(clean, "적용하지 못했습니다. 6201호는 지금 청소가 필요한 상태가 아닙니다.");
        expectFailed(broken, "적용하지 못했습니다. 6202호는 고장 처리된 호실입니다.");
        expectFailed(inactive, "적용하지 못했습니다. 6203호는 사용하지 않는 호실입니다.");
    }

    @Test
    @DisplayName("제안한 담당자가 그사이 사용 중지되면 I006, 다른 담당자를 고를 수 있게 PROPOSED 유지")
    void approve_inactiveAssignee() throws Exception {
        long task = task("6201", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        long proposalId = proposal(task, hk1);
        jdbcTemplate.update("UPDATE app_user SET active = false WHERE id = ?", hk1);

        approve(proposalId, null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I006"));
        assertThat(data.status(proposalId)).isEqualTo("PROPOSED");

        approve(proposalId, "{\"assigneeId\": " + hk2 + "}").andExpect(status().isOk());
        assertThat(waiting(hk2)).containsExactly(task);
    }

    private void expectFailed(long taskId, String message) throws Exception {
        long proposalId = proposal(taskId, hk1);
        approve(proposalId, null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I007"))
                .andExpect(jsonPath("$.message").value(message));
        assertThat(data.status(proposalId)).isEqualTo("APPLY_FAILED");
        assertThat(row(taskId)).containsEntry("status", "UNASSIGNED").containsEntry("ai_proposal_id", null);
    }

    private ResultActions approve(long proposalId, String body) throws Exception {
        var request = post("/api/proposals/{id}/approve", proposalId).session(admin);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request);
    }

    private long proposal(long taskId, long assigneeId) {
        return data.proposal(Proposal.of("HK_ASSIGN", "HOUSEKEEPING_TASK", taskId, 0).source("AI-2")
                .payload("{\"taskId\": %d, \"assigneeId\": %d, \"seq\": 1}".formatted(taskId, assigneeId)));
    }

    private long task(String roomNo, String hkStatus, String type, String status, Long assigneeId, Integer seq) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO housekeeping_task (room_id, task_type, business_date, status, assignee_id, seq,
                                               created_at, version)
                VALUES (?, ?, DATE '2026-12-04', ?, ?, ?, now(), 0) RETURNING id
                """, Long.class, data.room(roomNo, STD, hkStatus), type, status, assigneeId, seq);
    }

    private void arrival(String roomNo) {
        long reservationId = data.reservation(data.guest("도착"), STD, "2026-12-04", "2026-12-06");
        data.assignment(reservationId, roomId(roomNo), "2026-12-04", "2026-12-06");
    }

    private long roomId(String roomNo) {
        return jdbcTemplate.queryForObject("SELECT id FROM room WHERE room_no = ?", Long.class, roomNo);
    }

    private List<Long> waiting(long assigneeId) {
        return jdbcTemplate.queryForList("""
                SELECT id FROM housekeeping_task WHERE assignee_id = ? AND status = 'ASSIGNED' ORDER BY seq
                """, Long.class, assigneeId);
    }

    private Map<String, Object> row(long taskId) {
        return jdbcTemplate.queryForMap("""
                SELECT status, assignee_id, seq::int AS seq, ai_proposal_id, version
                FROM housekeeping_task WHERE id = ?
                """, taskId);
    }
}
