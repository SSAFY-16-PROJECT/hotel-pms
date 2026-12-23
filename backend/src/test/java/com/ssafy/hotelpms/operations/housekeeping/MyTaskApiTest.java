package com.ssafy.hotelpms.operations.housekeeping;

import static com.ssafy.hotelpms.operations.housekeeping.HousekeepingTestData.STD;
import static com.ssafy.hotelpms.operations.housekeeping.HousekeepingTestData.view;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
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
class MyTaskApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    HousekeepingTestData data;
    MockHttpSession park;
    long parkId;
    long leeId;
    List<ReservationView> frontDesk;

    @BeforeEach
    void setUp() {
        data = new HousekeepingTestData(jdbcTemplate);
        data.resetBase();
        park = data.login("my-hk-park", "박미숙", Role.HOUSEKEEPING);
        parkId = data.user("my-hk-park", "박미숙", Role.HOUSEKEEPING);
        leeId = data.user("my-hk-lee", "이정은", Role.HOUSEKEEPING);
        frontDesk = new ArrayList<>();
        doAnswer(invocation -> List.copyOf(frontDesk)).when(salesContract).findFrontDesk(any());
    }

    @Test
    @DisplayName("내 목록: 오늘 내 작업만. 진행 중 → 배정됨(순서, 순서 없으면 뒤) → 끝난 작업(최근 순). 도착은 이름·시각만, 메모는 마지막 줄")
    void myTasks_orderAndFields() throws Exception {
        long r1 = data.room("5101", STD, "CLEANING");
        long r2 = data.room("5102", STD, "DIRTY");
        long r3 = data.room("5103", STD, "DIRTY");
        long r4 = data.room("5104", STD, "DIRTY");
        long r5 = data.room("5105", STD, "CLEAN");
        long r6 = data.room("5106", STD, "DIRTY");
        long noSeq = data.task(r4, "CHECKOUT", "2026-12-04", "ASSIGNED", parkId);
        long second = data.task(r3, "STAYOVER", "2026-12-04", "ASSIGNED", parkId);
        long first = data.task(r2, "CHECKOUT", "2026-12-04", "ASSIGNED", parkId);
        long inProgress = data.task(r1, "CHECKOUT", "2026-12-04", "IN_PROGRESS", parkId);
        long done = data.task(r5, "CHECKOUT", "2026-12-04", "DONE", parkId);
        data.task(r6, "CHECKOUT", "2026-12-04", "ASSIGNED", leeId);
        data.task(r6, "STAYOVER", "2026-12-03", "ASSIGNED", parkId);
        jdbcTemplate.update("UPDATE housekeeping_task SET seq = 2 WHERE id = ?", second);
        jdbcTemplate.update("UPDATE housekeeping_task SET seq = 1 WHERE id = ?", first);
        jdbcTemplate.update("UPDATE housekeeping_task SET done_at = now() WHERE id = ?", done);
        data.memo(r2, "수건 교체\n[2026-12-04 10:00 박미숙] 수건 2장 추가 요청");
        arrival(r2, LocalTime.of(13, 0));

        myTasks().andExpect(jsonPath("$.data.businessDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.userName").value("박미숙"))
                .andExpect(jsonPath("$.data.totalCount").value(5))
                .andExpect(jsonPath("$.data.remainingCount").value(4))
                .andExpect(jsonPath("$.data.tasks[*].id").value(contains((int) inProgress, (int) first,
                        (int) second, (int) noSeq, (int) done)))
                .andExpect(jsonPath("$.data.tasks[1].roomNo").value("5102"))
                .andExpect(jsonPath("$.data.tasks[1].roomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data.tasks[1].seq").value(1))
                .andExpect(jsonPath("$.data.tasks[1].arrival.guestName").value("도착객"))
                .andExpect(jsonPath("$.data.tasks[1].arrival.arrivalAt").value("2026-12-04T13:00:00+09:00"))
                .andExpect(jsonPath("$.data.tasks[1].arrival.reservationNo").doesNotExist())
                .andExpect(jsonPath("$.data.tasks[1].roomMemo").value("[2026-12-04 10:00 박미숙] 수건 2장 추가 요청"))
                .andExpect(jsonPath("$.data.tasks[0].startedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.tasks[0].arrival").doesNotExist());
    }

    @Test
    @DisplayName("내 목록: 작업이 없으면 빈 배열")
    void myTasks_empty() throws Exception {
        myTasks().andExpect(jsonPath("$.data.totalCount").value(0))
                .andExpect(jsonPath("$.data.tasks", hasSize(0)));
    }

    @Test
    @DisplayName("시작: 작업 IN_PROGRESS·시작 시각, 호실 CLEANING")
    void start() throws Exception {
        long room = data.room("5101", STD, "DIRTY");
        long task = data.task(room, "CHECKOUT", "2026-12-04", "ASSIGNED", parkId);

        action(task, "start").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.taskId").value(task))
                .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.data.startedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.roomId").value(room))
                .andExpect(jsonPath("$.data.roomNo").value("5101"))
                .andExpect(jsonPath("$.data.hkStatus").value("CLEANING"));
        assertThat(hkStatus(room)).isEqualTo("CLEANING");
    }

    @Test
    @DisplayName("시작: 내게 진행 중 작업이 있으면 422 O052, 그 호실에 다른 진행 중 작업이 있으면 422 O051")
    void start_inProgressExists() throws Exception {
        long busy = data.room("5101", STD, "CLEANING");
        long room = data.room("5102", STD, "DIRTY");
        data.task(busy, "CHECKOUT", "2026-12-04", "IN_PROGRESS", parkId);
        long mine = data.task(room, "CHECKOUT", "2026-12-04", "ASSIGNED", parkId);

        action(mine, "start").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O052"))
                .andExpect(jsonPath("$.message").value("진행 중인 작업을 먼저 끝내십시오"));

        long shared = data.room("5103", STD, "CLEANING");
        data.task(shared, "CHECKOUT", "2026-12-04", "IN_PROGRESS", leeId);
        long stayover = data.task(shared, "STAYOVER", "2026-12-04", "ASSIGNED", parkId);
        jdbcTemplate.update("UPDATE housekeeping_task SET status = 'DONE', done_at = now() WHERE room_id = ?", busy);
        action(stayover, "start").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O051"));
        assertThat(taskStatus(mine)).isEqualTo("ASSIGNED");
    }

    @Test
    @DisplayName("완료: 작업 DONE·완료 시각, 호실 CLEAN")
    void finish() throws Exception {
        long room = data.room("5101", STD, "CLEANING");
        long task = data.task(room, "CHECKOUT", "2026-12-04", "IN_PROGRESS", parkId);

        action(task, "done").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DONE"))
                .andExpect(jsonPath("$.data.doneAt").isNotEmpty())
                .andExpect(jsonPath("$.data.hkStatus").value("CLEAN"));
        assertThat(hkStatus(room)).isEqualTo("CLEAN");
    }

    @Test
    @DisplayName("완료: 연박 정비 중에 비운 호실은 정비를 끝내도 DIRTY, 퇴실 정비까지 끝내야 CLEAN")
    void finish_stayoverWithCheckoutLeft() throws Exception {
        long room = data.room("5101", STD, "DIRTY");
        long stayover = data.task(room, "STAYOVER", "2026-12-04", "IN_PROGRESS", parkId);
        long checkout = data.task(room, "CHECKOUT", "2026-12-04", "UNASSIGNED", null);

        action(stayover, "done").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DONE"))
                .andExpect(jsonPath("$.data.hkStatus").value("DIRTY"));
        assertThat(hkStatus(room)).isEqualTo("DIRTY");

        jdbcTemplate.update("UPDATE housekeeping_task SET status = 'ASSIGNED', assignee_id = ? WHERE id = ?",
                parkId, checkout);
        action(checkout, "start").andExpect(status().isOk());
        action(checkout, "done").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hkStatus").value("CLEAN"));
    }

    @Test
    @DisplayName("건너뛰기: SKIPPED·이유·건너뛴 시각. 배정됨이면 호실 그대로, 진행 중이었으면 CLEANING → DIRTY")
    void skip() throws Exception {
        long waiting = data.room("5101", STD, "DIRTY");
        long cleaning = data.room("5102", STD, "CLEANING");
        long assigned = data.task(waiting, "STAYOVER", "2026-12-04", "ASSIGNED", parkId);
        long inProgress = data.task(cleaning, "STAYOVER", "2026-12-04", "IN_PROGRESS", parkId);

        skip(assigned, "DND").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SKIPPED"))
                .andExpect(jsonPath("$.data.skipReason").value("DND"))
                .andExpect(jsonPath("$.data.doneAt").isNotEmpty())
                .andExpect(jsonPath("$.data.hkStatus").value("DIRTY"));
        skip(inProgress, "REFUSED").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.skipReason").value("REFUSED"))
                .andExpect(jsonPath("$.data.hkStatus").value("DIRTY"));
        assertThat(hkStatus(cleaning)).isEqualTo("DIRTY");
    }

    @Test
    @DisplayName("건너뛰기 이유가 없거나 SUPERSEDED면 400")
    void skip_invalidReason() throws Exception {
        long task = data.task(data.room("5101", STD, "DIRTY"), "STAYOVER", "2026-12-04", "ASSIGNED", parkId);

        skip(task, "SUPERSEDED").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("C002"));
        mockMvc.perform(post("/api/hk/tasks/{id}/skip", task).session(park)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        assertThat(taskStatus(task)).isEqualTo("ASSIGNED");
    }

    @Test
    @DisplayName("남의 작업 403 O053, 상태가 맞지 않거나 지난 날 작업 409 O054, 없는 작업 404")
    void errors() throws Exception {
        long room = data.room("5101", STD, "DIRTY");
        long others = data.task(room, "CHECKOUT", "2026-12-04", "ASSIGNED", leeId);
        long assigned = data.task(room, "STAYOVER", "2026-12-04", "ASSIGNED", parkId);
        long yesterday = data.task(room, "STAYOVER", "2026-12-03", "ASSIGNED", parkId);

        action(others, "start").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("O053"))
                .andExpect(jsonPath("$.message").value("내 작업이 아닙니다"));
        action(assigned, "done").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("O054"));
        action(yesterday, "start").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("O054"));
        action(Long.MAX_VALUE, "start").andExpect(status().isNotFound());
        assertThat(hkStatus(room)).isEqualTo("DIRTY");
    }

    private ResultActions myTasks() throws Exception {
        return mockMvc.perform(get("/api/hk/tasks").session(park)).andExpect(status().isOk());
    }

    private ResultActions action(long taskId, String name) throws Exception {
        return mockMvc.perform(post("/api/hk/tasks/{id}/" + name, taskId).session(park));
    }

    private ResultActions skip(long taskId, String reason) throws Exception {
        return mockMvc.perform(post("/api/hk/tasks/{id}/skip", taskId).session(park)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reason\": \"%s\"}".formatted(reason)));
    }

    private String hkStatus(long roomId) {
        return jdbcTemplate.queryForObject("SELECT hk_status FROM room WHERE id = ?", String.class, roomId);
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
