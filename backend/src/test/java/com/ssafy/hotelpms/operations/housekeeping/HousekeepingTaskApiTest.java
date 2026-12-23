package com.ssafy.hotelpms.operations.housekeeping;

import static com.ssafy.hotelpms.operations.housekeeping.HousekeepingTestData.DLX;
import static com.ssafy.hotelpms.operations.housekeeping.HousekeepingTestData.STD;
import static com.ssafy.hotelpms.operations.housekeeping.HousekeepingTestData.view;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalTime;
import java.util.ArrayList;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HousekeepingTaskApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    HousekeepingTestData data;
    MockHttpSession admin;
    long adminId;
    long park;
    long lee;
    List<ReservationView> frontDesk;

    @BeforeEach
    void setUp() {
        data = new HousekeepingTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("task-admin", Role.ADMIN);
        adminId = data.user("task-admin", "task-admin", Role.ADMIN);
        park = data.user("task-hk-park", "박미숙", Role.HOUSEKEEPING);
        lee = data.user("task-hk-lee", "이정은", Role.HOUSEKEEPING);
        frontDesk = new ArrayList<>();
        doAnswer(invocation -> List.copyOf(frontDesk)).when(salesContract).findFrontDesk(any());
    }

    @Test
    @DisplayName("목록 순서: 오늘 도착 방(도착 일시 순) → 퇴실 정비 → 연박 정비, 같은 순위는 호실 번호 순. 얼리 체크인 요청 표시")
    void tasks_priorityOrder() throws Exception {
        long late = data.room("5101", STD, "DIRTY");
        long early = data.room("5102", DLX, "DIRTY");
        long checkoutB = data.room("5204", STD, "DIRTY");
        long checkoutA = data.room("5203", STD, "DIRTY");
        long stayover = data.room("5301", STD, "DIRTY");
        data.task(stayover, "STAYOVER", "2026-12-04", "UNASSIGNED", null);
        data.task(checkoutB, "CHECKOUT", "2026-12-04", "UNASSIGNED", null);
        data.task(late, "CHECKOUT", "2026-12-04", "UNASSIGNED", null);
        data.task(checkoutA, "CHECKOUT", "2026-12-04", "UNASSIGNED", null);
        long earlyTask = data.task(early, "CHECKOUT", "2026-12-04", "ASSIGNED", park);
        arrival(late, LocalTime.of(16, 0));
        arrival(early, LocalTime.of(13, 0));

        tasks("").andExpect(jsonPath("$.data.tasks[*].roomNo").value(contains("5102", "5101", "5203", "5204", "5301")))
                .andExpect(jsonPath("$.data.tasks[0].id").value(earlyTask))
                .andExpect(jsonPath("$.data.tasks[0].roomTypeCode").value("DLX"))
                .andExpect(jsonPath("$.data.tasks[0].floor").value(51))
                .andExpect(jsonPath("$.data.tasks[0].taskType").value("CHECKOUT"))
                .andExpect(jsonPath("$.data.tasks[0].status").value("ASSIGNED"))
                .andExpect(jsonPath("$.data.tasks[0].assigneeId").value(park))
                .andExpect(jsonPath("$.data.tasks[0].assigneeName").value("박미숙"))
                .andExpect(jsonPath("$.data.tasks[0].version").value(0))
                .andExpect(jsonPath("$.data.tasks[0].priority.rank").value(1))
                .andExpect(jsonPath("$.data.tasks[0].priority.kind").value("ARRIVAL"))
                .andExpect(jsonPath("$.data.tasks[0].priority.arrivalAt").value("2026-12-04T13:00:00+09:00"))
                .andExpect(jsonPath("$.data.tasks[0].priority.earlyCheckInRequested").value(true))
                .andExpect(jsonPath("$.data.tasks[1].priority.earlyCheckInRequested").value(false))
                .andExpect(jsonPath("$.data.tasks[2].priority.kind").value("CHECKOUT"))
                .andExpect(jsonPath("$.data.tasks[2].priority.rank").value(2))
                .andExpect(jsonPath("$.data.tasks[2].priority.arrivalAt").doesNotExist())
                .andExpect(jsonPath("$.data.tasks[4].priority.kind").value("STAYOVER"))
                .andExpect(jsonPath("$.data.tasks[4].priority.rank").value(3));
    }

    @Test
    @DisplayName("사용을 끈 호실의 미배정 작업은 목록과 미배정 수에서 빠지고, 다시 켜면 나옴")
    void tasks_inactiveRoom() throws Exception {
        long active = data.room("5101", STD, "DIRTY");
        long inactive = data.room("5102", STD, "DIRTY");
        long cleaned = data.room("5103", STD, "CLEAN");
        long shown = data.task(active, "CHECKOUT", "2026-12-04", "UNASSIGNED", null);
        data.task(inactive, "CHECKOUT", "2026-12-04", "UNASSIGNED", null);
        data.task(cleaned, "CHECKOUT", "2026-12-04", "DONE", park);
        data.deactivate(inactive);
        data.deactivate(cleaned);

        tasks("").andExpect(jsonPath("$.data.counts.all").value(2))
                .andExpect(jsonPath("$.data.counts.unassigned").value(1))
                .andExpect(jsonPath("$.data.counts.done").value(1))
                .andExpect(jsonPath("$.data.tasks[?(@.status == 'UNASSIGNED')].id").value(contains((int) shown)));

        jdbcTemplate.update("UPDATE room SET active = true WHERE id = ?", inactive);
        tasks("").andExpect(jsonPath("$.data.counts.unassigned").value(2));
    }

    @Test
    @DisplayName("개수(완료 = DONE + SKIPPED)와 직원별 요약: 맡은 작업, 남은 작업(배정됨·진행 중), 층")
    void tasks_countsAndStaff() throws Exception {
        long room1 = data.room("5101", STD, "DIRTY");
        long room2 = data.room("5301", STD, "DIRTY");
        long room3 = data.room("5302", STD, "CLEANING");
        long room4 = data.room("5401", STD, "CLEAN");
        long room5 = data.room("5402", STD, "DIRTY");
        data.task(room1, "CHECKOUT", "2026-12-04", "UNASSIGNED", null);
        data.task(room2, "CHECKOUT", "2026-12-04", "ASSIGNED", park);
        data.task(room3, "STAYOVER", "2026-12-04", "IN_PROGRESS", park);
        data.task(room4, "CHECKOUT", "2026-12-04", "DONE", park);
        long skipped = data.task(room5, "STAYOVER", "2026-12-04", "SKIPPED", lee);
        jdbcTemplate.update("UPDATE housekeeping_task SET skip_reason = 'DND' WHERE id = ?", skipped);
        data.task(room5, "CHECKOUT", "2026-12-03", "UNASSIGNED", null);

        tasks("").andExpect(jsonPath("$.data.businessDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.date").value("2026-12-04"))
                .andExpect(jsonPath("$.data.editable").value(true))
                .andExpect(jsonPath("$.data.counts.all").value(5))
                .andExpect(jsonPath("$.data.counts.unassigned").value(1))
                .andExpect(jsonPath("$.data.counts.assigned").value(1))
                .andExpect(jsonPath("$.data.counts.inProgress").value(1))
                .andExpect(jsonPath("$.data.counts.done").value(2))
                .andExpect(jsonPath("$.data.tasks[?(@.id == " + skipped + ")].skipReason").value(contains("DND")))
                .andExpect(jsonPath("$.data.staff[?(@.userId == " + park + ")].loginId").value(contains("task-hk-park")))
                .andExpect(jsonPath("$.data.staff[?(@.userId == " + park + ")].taskCount").value(contains(3)))
                .andExpect(jsonPath("$.data.staff[?(@.userId == " + park + ")].remainingCount").value(contains(2)))
                .andExpect(jsonPath("$.data.staff[?(@.userId == " + park + ")].floors[*]").value(contains(53, 54)))
                .andExpect(jsonPath("$.data.staff[?(@.userId == " + lee + ")].remainingCount").value(contains(0)));
    }

    @Test
    @DisplayName("지난 날 조회는 그날 작업만, 고칠 수 없음(editable false)")
    void tasks_pastDate_readOnly() throws Exception {
        long room = data.room("5101", STD, "DIRTY");
        long yesterday = data.task(room, "CHECKOUT", "2026-12-03", "DONE", park);
        data.task(room, "STAYOVER", "2026-12-04", "UNASSIGNED", null);

        tasks("2026-12-03").andExpect(jsonPath("$.data.date").value("2026-12-03"))
                .andExpect(jsonPath("$.data.editable").value(false))
                .andExpect(jsonPath("$.data.tasks", hasSize(1)))
                .andExpect(jsonPath("$.data.tasks[0].id").value(yesterday));
    }

    @Test
    @DisplayName("목록 오류: 날짜 형식 400, 하우스키핑 403")
    void tasks_errors() throws Exception {
        mockMvc.perform(get("/api/housekeeping/tasks").param("date", "12/04").session(admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"));
        mockMvc.perform(get("/api/housekeeping/tasks").session(data.login("task-hk-login", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("배정 저장: 담당을 정하면 ASSIGNED·순서, 지우면 UNASSIGNED·순서 없음. 버전 +1, 감사 로그 UPDATE")
    void save_assignAndUnassign() throws Exception {
        long room1 = data.room("5101", STD, "DIRTY");
        long room2 = data.room("5102", STD, "DIRTY");
        long unassigned = data.task(room1, "CHECKOUT", "2026-12-04", "UNASSIGNED", null);
        long assigned = data.task(room2, "STAYOVER", "2026-12-04", "ASSIGNED", park);
        jdbcTemplate.update("UPDATE housekeeping_task SET seq = 2 WHERE id = ?", assigned);

        save("""
                [{"taskId": %d, "assigneeId": %d, "seq": 3, "version": 0},
                 {"taskId": %d, "assigneeId": null, "seq": 5, "version": 0}]
                """.formatted(unassigned, lee, assigned))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.savedCount").value(2))
                .andExpect(jsonPath("$.data.tasks[?(@.id == " + unassigned + ")].status").value(contains("ASSIGNED")))
                .andExpect(jsonPath("$.data.tasks[?(@.id == " + unassigned + ")].assigneeName").value(contains("이정은")))
                .andExpect(jsonPath("$.data.tasks[?(@.id == " + unassigned + ")].seq").value(contains(3)))
                .andExpect(jsonPath("$.data.tasks[?(@.id == " + unassigned + ")].version").value(contains(1)))
                .andExpect(jsonPath("$.data.tasks[?(@.id == " + assigned + ")].status").value(contains("UNASSIGNED")))
                .andExpect(jsonPath("$.data.tasks[?(@.id == " + assigned + ")].seq").value(contains((Object) null)));

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, assignee_id, seq FROM housekeeping_task WHERE id = ?", assigned);
        assertThat(row.get("status")).isEqualTo("UNASSIGNED");
        assertThat(row.get("assignee_id")).isNull();
        assertThat(row.get("seq")).isNull();
        Map<String, Object> audit = jdbcTemplate.queryForMap("""
                SELECT actor_id, before->>'status' AS before_status, after->>'status' AS after_status,
                       after->>'assigneeId' AS after_assignee
                FROM audit_log WHERE target_type = 'HOUSEKEEPING_TASK' AND target_id = ? AND action = 'UPDATE'
                ORDER BY id DESC LIMIT 1
                """, unassigned);
        assertThat(audit.get("actor_id")).isEqualTo(adminId);
        assertThat(audit.get("before_status")).isEqualTo("UNASSIGNED");
        assertThat(audit.get("after_status")).isEqualTo("ASSIGNED");
        assertThat(audit.get("after_assignee")).isEqualTo(String.valueOf(lee));
    }

    @Test
    @DisplayName("버전이 다르면 409 C004, 같은 요청의 다른 작업도 저장하지 않음")
    void save_staleVersion_allOrNothing() throws Exception {
        long room1 = data.room("5101", STD, "DIRTY");
        long room2 = data.room("5102", STD, "DIRTY");
        long first = data.task(room1, "CHECKOUT", "2026-12-04", "UNASSIGNED", null);
        long stale = data.task(room2, "CHECKOUT", "2026-12-04", "UNASSIGNED", null);
        jdbcTemplate.update("UPDATE housekeeping_task SET version = 2 WHERE id = ?", stale);

        save("""
                [{"taskId": %d, "assigneeId": %d, "seq": 1, "version": 0},
                 {"taskId": %d, "assigneeId": %d, "seq": 2, "version": 1}]
                """.formatted(first, park, stale, park))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("C004"));
        assertThat(taskStatus(first)).isEqualTo("UNASSIGNED");
    }

    @Test
    @DisplayName("시작된 작업은 409 O055(누가 어느 호실), 끝난 작업·다른 날 작업은 409 O054")
    void save_changedTasks() throws Exception {
        long room1 = data.room("5101", STD, "CLEANING");
        long room2 = data.room("5102", STD, "CLEAN");
        long room3 = data.room("5103", STD, "DIRTY");
        long started = data.task(room1, "CHECKOUT", "2026-12-04", "IN_PROGRESS", park);
        long done = data.task(room2, "CHECKOUT", "2026-12-04", "DONE", lee);
        long yesterday = data.task(room3, "CHECKOUT", "2026-12-03", "UNASSIGNED", null);

        save(one(started, lee, 1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("O055"))
                .andExpect(jsonPath("$.message").value("박미숙이 5101 청소를 시작해 바꿀 수 없습니다"));
        save(one(done, park, 1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("O054"));
        save(one(yesterday, park, 1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("O054"));
    }

    @Test
    @DisplayName("하우스키핑 계정이 아니면 422 O056")
    void save_notHousekeeper() throws Exception {
        long task = data.task(data.room("5101", STD, "DIRTY"), "CHECKOUT", "2026-12-04", "UNASSIGNED", null);

        save(one(task, adminId, 1)).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O056"));
        assertThat(taskStatus(task)).isEqualTo("UNASSIGNED");
    }

    @Test
    @DisplayName("입력 오류 400(빈 배열, 버전 없음, 순서 0, 같은 작업 두 번), 없는 작업 404")
    void save_invalidInput() throws Exception {
        long task = data.task(data.room("5101", STD, "DIRTY"), "CHECKOUT", "2026-12-04", "UNASSIGNED", null);

        save("[]").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("C002"));
        save("[{\"taskId\": %d, \"assigneeId\": %d}]".formatted(task, park))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("C002"));
        save(one(task, park, 0)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("C002"));
        save("[%s, %s]".formatted(item(task, park, 1), item(task, lee, 2)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("C002"));
        save(one(Long.MAX_VALUE, park, 1)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
        assertThat(taskStatus(task)).isEqualTo("UNASSIGNED");
    }

    private ResultActions tasks(String date) throws Exception {
        return mockMvc.perform(get("/api/housekeeping/tasks").param("date", date).session(admin))
                .andExpect(status().isOk());
    }

    private ResultActions save(String body) throws Exception {
        return mockMvc.perform(put("/api/housekeeping/tasks/assignments").session(admin)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String one(long taskId, long assigneeId, int seq) {
        return "[" + item(taskId, assigneeId, seq) + "]";
    }

    private static String item(long taskId, long assigneeId, int seq) {
        return "{\"taskId\": %d, \"assigneeId\": %d, \"seq\": %d, \"version\": 0}".formatted(taskId, assigneeId, seq);
    }

    private String taskStatus(long taskId) {
        return jdbcTemplate.queryForObject("SELECT status FROM housekeeping_task WHERE id = ?", String.class, taskId);
    }

    private void arrival(long roomId, LocalTime eta) {
        long guestId = data.guest("도착객");
        long reservationId = data.reservation(guestId, "CONFIRMED", "2026-12-04", "2026-12-05");
        data.assignment(reservationId, roomId, "2026-12-04", "2026-12-05");
        frontDesk.add(view(reservationId, guestId, "CONFIRMED", "2026-12-04", "2026-12-05", eta));
    }
}
