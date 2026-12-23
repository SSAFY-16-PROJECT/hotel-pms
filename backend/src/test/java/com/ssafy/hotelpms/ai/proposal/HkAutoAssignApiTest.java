package com.ssafy.hotelpms.ai.proposal;

import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.STD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = "spring.ai.openai.api-key=test-key")
class HkAutoAssignApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoBean
    ChatModel chatModel;

    ProposalTestData data;
    MockHttpSession admin;
    long adminId;
    long hk1;
    long hk2;
    List<Long> hiddenRooms;
    List<Long> hiddenUsers;

    @BeforeEach
    void setUp() {
        data = new ProposalTestData(jdbcTemplate);
        data.resetBase();
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("GMS unavailable"));
        admin = data.login("proposal-admin", Role.ADMIN);
        adminId = data.user("proposal-admin", Role.ADMIN);
        hk1 = data.user("proposal-hk1", Role.HOUSEKEEPING);
        hk2 = data.user("proposal-hk2", Role.HOUSEKEEPING);
        hiddenRooms = jdbcTemplate.queryForList("""
                UPDATE room SET active = false WHERE active AND floor NOT BETWEEN 60 AND 69 RETURNING id
                """, Long.class);
        hiddenUsers = jdbcTemplate.queryForList("""
                UPDATE app_user SET active = false
                WHERE active AND role = 'HOUSEKEEPING' AND id NOT IN (?, ?) RETURNING id
                """, Long.class, hk1, hk2);
        jdbcTemplate.update("UPDATE app_user SET active = true WHERE id IN (?, ?)", hk1, hk2);
    }

    @AfterEach
    void tearDown() {
        hiddenRooms.forEach(id -> jdbcTemplate.update("UPDATE room SET active = true WHERE id = ?", id));
        hiddenUsers.forEach(id -> jdbcTemplate.update("UPDATE app_user SET active = true WHERE id = ?", id));
    }

    @Test
    @DisplayName("작업마다 HK_ASSIGN 제안 하나: 대상 버전·영업일, 묶음 id 하나, 담당자·순서·우선순위, 이유, 감사 로그 CREATE(AI)")
    void createsProposals() throws Exception {
        long urgent = task("6101", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        arrival("6101", "13:00");
        long checkout = task("6102", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        long stayover = task("6901", "DIRTY", "STAYOVER", "UNASSIGNED", null, null);
        long lateArrival = task("6902", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        arrival("6902", "18:00");

        String body = run()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.targetBusinessDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.createdCount").value(4))
                .andExpect(jsonPath("$.data.assigneeCount").value(2))
                .andExpect(jsonPath("$.data.expiredCount").value(0))
                .andExpect(jsonPath("$.data.memoSummarized").value(true))
                .andReturn().getResponse().getContentAsString();
        String batchId = JsonPath.read(body, "$.data.batchId");

        List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                SELECT kind, source_feature, batch_id::text AS batch_id, target_type, target_version,
                       target_business_date::text AS date, status
                FROM ai_proposal
                """);
        assertThat(rows).hasSize(4).allSatisfy(row -> assertThat(row)
                .containsEntry("kind", "HK_ASSIGN").containsEntry("source_feature", "AI-2")
                .containsEntry("batch_id", batchId).containsEntry("target_type", "HOUSEKEEPING_TASK")
                .containsEntry("target_version", 0).containsEntry("date", "2026-12-04")
                .containsEntry("status", "PROPOSED"));

        String first = payload(urgent);
        assertThat(JsonPath.<String>read(first, "$.priority")).isEqualTo("EARLY_CHECK_IN");
        assertThat(JsonPath.<String>read(first, "$.roomNo")).isEqualTo("6101");
        assertThat(JsonPath.<Integer>read(first, "$.floor")).isEqualTo(61);
        assertThat(JsonPath.<Integer>read(first, "$.seq")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(first, "$.requestedBy").longValue()).isEqualTo(adminId);
        assertThat(JsonPath.<String>read(payload(lateArrival), "$.priority")).isEqualTo("ARRIVAL_SOON");
        assertThat(JsonPath.<Integer>read(payload(lateArrival), "$.seq")).isEqualTo(1);
        assertThat(assignee(urgent)).isEqualTo(assignee(checkout)).isNotEqualTo(assignee(stayover));
        assertThat(assignee(lateArrival)).isEqualTo(assignee(stayover));
        assertThat(reason(urgent)).isEqualTo("13:00 도착 예정(얼리 체크인), 61층 2실 묶음");
        assertThat(reason(checkout)).isEqualTo("퇴실 정비, 61층 2실 묶음");
        assertThat(reason(stayover)).isEqualTo("연박 정비, 69층 2실 묶음");
        assertThat(reason(lateArrival)).isEqualTo("18:00 도착 예정, 69층 2실 묶음");

        assertThat(jdbcTemplate.queryForList("""
                SELECT a.actor_type FROM audit_log a JOIN ai_proposal p ON p.id = a.target_id
                WHERE a.target_type = 'AI_PROPOSAL' AND a.action = 'CREATE' AND p.batch_id = ?::uuid
                """, String.class, batchId)).containsExactly("AI", "AI", "AI", "AI");
    }

    @Test
    @DisplayName("이미 청소된 방, 청소 중인 방, 고장·사용 안 하는 방, 이미 배정된 작업은 대상이 아님")
    void excludesRoomsThatNeedNoCleaning() throws Exception {
        task("6101", "CLEAN", "CHECKOUT", "UNASSIGNED", null, null);
        task("6102", "INSPECTED", "CHECKOUT", "UNASSIGNED", null, null);
        task("6103", "CLEANING", "CHECKOUT", "UNASSIGNED", null, null);
        task("6104", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        data.outOfOrder(roomId("6104"), "2026-12-03", "2026-12-04");
        task("6105", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        jdbcTemplate.update("UPDATE room SET active = false WHERE room_no = '6105'");
        task("6106", "DIRTY", "CHECKOUT", "ASSIGNED", hk1, 1);

        run()
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I009"))
                .andExpect(jsonPath("$.message").value("오늘 미배정 청소 작업이 없습니다."));

        long target = task("6107", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        run().andExpect(status().isOk()).andExpect(jsonPath("$.data.createdCount").value(1));
        assertThat(assignee(target)).isEqualTo(hk2);
    }

    @Test
    @DisplayName("체크아웃하지 않은 손님이 있는 방은 퇴실 정비 작업이 없어 제안되지 않음")
    void guestNotCheckedOut() throws Exception {
        long leaving = data.reservation(data.guest("퇴실전"), STD, "2026-12-02", "2026-12-04");
        jdbcTemplate.update("UPDATE reservation SET status = 'IN_HOUSE' WHERE id = ?", leaving);
        data.assignment(leaving, data.room("6101", STD, "DIRTY"), "2026-12-02", "2026-12-04");
        long arriving = data.reservation(data.guest("도착"), STD, "2026-12-04", "2026-12-06");
        data.assignment(arriving, roomId("6101"), "2026-12-04", "2026-12-06");
        long vacated = task("6102", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);

        run().andExpect(status().isOk()).andExpect(jsonPath("$.data.createdCount").value(1));

        assertThat(jdbcTemplate.queryForList("SELECT target_id FROM ai_proposal", Long.class))
                .containsExactly(vacated);
    }

    @Test
    @DisplayName("사용 중인 하우스키핑 계정이 없으면 I010")
    void noHousekeeper() throws Exception {
        task("6101", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        jdbcTemplate.update("UPDATE app_user SET active = false WHERE id IN (?, ?)", hk1, hk2);

        run()
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I010"));
    }

    @Test
    @DisplayName("다시 실행하면 옛 제안은 EXPIRED, 새 제안이 생김")
    void rerunExpiresOld() throws Exception {
        task("6101", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        task("6102", "DIRTY", "STAYOVER", "UNASSIGNED", null, null);
        run().andExpect(status().isOk());

        run().andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdCount").value(2))
                .andExpect(jsonPath("$.data.expiredCount").value(2));

        assertThat(jdbcTemplate.queryForList("SELECT status FROM ai_proposal ORDER BY id", String.class))
                .containsExactly("EXPIRED", "EXPIRED", "PROPOSED", "PROPOSED");
    }

    @Test
    @DisplayName("낮에 다시 실행해 모두 승인하면 제안한 순서 그대로 저장되고, 급한 방이 남은 연박 정비보다 앞")
    void secondRunThenApproveAll() throws Exception {
        for (long hk : List.of(hk1, hk2)) {
            int floor = hk == hk1 ? 61 : 62;
            task(floor + "01", "CLEAN", "STAYOVER", "DONE", hk, 1);
            task(floor + "02", "CLEANING", "STAYOVER", "IN_PROGRESS", hk, 2);
            task(floor + "03", "DIRTY", "STAYOVER", "ASSIGNED", hk, 3);
            task(floor + "04", "DIRTY", "STAYOVER", "ASSIGNED", hk, 4);
        }
        for (String roomNo : List.of("6105", "6205")) {
            task(roomNo, "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
            arrival(roomNo, "14:00");
        }
        task("6106", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        task("6206", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        run().andExpect(status().isOk()).andExpect(jsonPath("$.data.createdCount").value(4));

        String list = mockMvc.perform(get("/api/proposals").param("kind", "HK_ASSIGN").session(admin))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        mockMvc.perform(post("/api/proposals/approve").session(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ids\": " + JsonPath.<List<Integer>>read(list, "$.data.content[*].id") + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appliedCount").value(4));

        for (long hk : List.of(hk1, hk2)) {
            List<String> rooms = jdbcTemplate.queryForList("""
                    SELECT r.room_no FROM housekeeping_task t JOIN room r ON r.id = t.room_id
                    WHERE t.assignee_id = ? AND t.status = 'ASSIGNED' ORDER BY t.seq
                    """, String.class, hk);
            String floor = hk == hk1 ? "61" : "62";
            assertThat(rooms).containsExactly(floor + "05", floor + "06", floor + "03", floor + "04");
        }
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM ai_proposal p JOIN housekeeping_task t ON t.ai_proposal_id = p.id
                WHERE (p.payload ->> 'seq')::int = t.seq AND (p.payload ->> 'assigneeId')::bigint = t.assignee_id
                """, Integer.class)).isEqualTo(4);
    }

    @Test
    @DisplayName("메모 요약은 payload와 이유에 남고, 연락처와 신고한 직원 이름은 빼고 보낸다")
    void summarizesMemo() throws Exception {
        long task = task("6101", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        mockMvc.perform(post("/api/rooms/{id}/issue-reports", roomId("6101"))
                        .session(data.login("proposal-hk1", Role.HOUSEKEEPING))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memo\": \"어린이 침대 필요, 010-1234-5678\"}"))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject("SELECT memo FROM room WHERE room_no = '6101'", String.class))
                .contains("proposal-hk1");
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        doReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("""
                {"items": [{"taskId": %d, "summary": "어린이 침대 준비", "reason": "퇴실 정비, 어린이 침대 준비"}]}
                """.formatted(task)))))).when(chatModel).call(prompt.capture());

        run().andExpect(status().isOk()).andExpect(jsonPath("$.data.memoSummarized").value(true));

        assertThat(JsonPath.<String>read(payload(task), "$.memoSummary")).isEqualTo("어린이 침대 준비");
        assertThat(reason(task)).isEqualTo("퇴실 정비, 어린이 침대 준비");
        assertThat(prompt.getValue().getContents()).contains("어린이 침대 필요, [연락처]").doesNotContain("1234", "proposal-hk1");
    }

    @Test
    @DisplayName("LLM이 실패해도 규칙 결과로 제안하고 memoSummarized는 false(UC-23 4e)")
    void llmFailure() throws Exception {
        long task = task("6101", "DIRTY", "CHECKOUT", "UNASSIGNED", null, null);
        jdbcTemplate.update("UPDATE room SET memo = '창문 확인' WHERE room_no = '6101'");

        run().andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createdCount").value(1))
                .andExpect(jsonPath("$.data.memoSummarized").value(false));

        assertThat(JsonPath.<String>read(payload(task), "$.memoSummary")).isNull();
        assertThat(reason(task)).isEqualTo("퇴실 정비, 작업 수 맞춤");
    }

    @Test
    @DisplayName("하우스키핑은 403")
    void housekeepingForbidden() throws Exception {
        mockMvc.perform(post("/api/ai/hk-assignments").session(data.login("proposal-hk1", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden());
    }

    private ResultActions run() throws Exception {
        return mockMvc.perform(post("/api/ai/hk-assignments").session(admin));
    }

    private long task(String roomNo, String hkStatus, String type, String status, Long assigneeId, Integer seq) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO housekeeping_task (room_id, task_type, business_date, status, assignee_id, seq,
                                               created_at, version)
                VALUES (?, ?, DATE '2026-12-04', ?, ?, ?, now(), 0) RETURNING id
                """, Long.class, data.room(roomNo, STD, hkStatus), type, status, assigneeId, seq);
    }

    private void arrival(String roomNo, String eta) {
        long reservationId = data.reservation(data.guest("도착"), STD, "2026-12-04", "2026-12-06");
        jdbcTemplate.update("UPDATE reservation SET eta = ?::time WHERE id = ?", eta, reservationId);
        data.assignment(reservationId, roomId(roomNo), "2026-12-04", "2026-12-06");
    }

    private long roomId(String roomNo) {
        return jdbcTemplate.queryForObject("SELECT id FROM room WHERE room_no = ?", Long.class, roomNo);
    }

    private String payload(long taskId) {
        return jdbcTemplate.queryForObject("""
                SELECT payload::text FROM ai_proposal WHERE target_id = ? AND status = 'PROPOSED'
                """, String.class, taskId);
    }

    private long assignee(long taskId) {
        return JsonPath.<Integer>read(payload(taskId), "$.assigneeId").longValue();
    }

    private String reason(long taskId) {
        return jdbcTemplate.queryForObject("""
                SELECT reason FROM ai_proposal WHERE target_id = ? AND status = 'PROPOSED'
                """, String.class, taskId);
    }
}
