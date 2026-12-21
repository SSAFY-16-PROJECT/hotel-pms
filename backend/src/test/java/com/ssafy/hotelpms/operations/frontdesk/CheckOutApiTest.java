package com.ssafy.hotelpms.operations.frontdesk;

import static com.ssafy.hotelpms.operations.frontdesk.FrontDeskTestData.STD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.CheckOutCommand;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CheckOutApiTest {

    private static final LocalDate DEC_04 = LocalDate.parse("2026-12-04");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    DataSource dataSource;

    @MockitoSpyBean
    SalesContractService salesContract;

    FrontDeskTestData data;
    MockHttpSession admin;
    long adminId;
    Map<Long, ReservationView> views;
    long guestId;
    long reservationId;
    long roomId;
    long folioId;

    @BeforeEach
    void setUp() {
        data = new FrontDeskTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("checkout-admin", Role.ADMIN);
        adminId = data.user("checkout-admin", Role.ADMIN);
        views = new ConcurrentHashMap<>();
        doAnswer(invocation -> ((Collection<?>) invocation.getArgument(0)).stream()
                .map(views::get)
                .filter(Objects::nonNull)
                .toList())
                .when(salesContract).findReservations(anyCollection());
        // 판매 쪽 대신: CHECKED_OUT, 버전 + 1
        doAnswer(invocation -> {
            CheckOutCommand command = invocation.getArgument(0);
            ReservationView view = views.get(command.reservationId());
            return FrontDeskTestData.summary(view, "CHECKED_OUT", null, view.version() + 1);
        }).when(salesContract).checkOut(any());

        guestId = data.guest("한지우", null);
        roomId = data.room("7201", STD, "INSPECTED");
        reservationId = inHouse(roomId);
        folioId = settledFolio(reservationId);
    }

    @Test
    @DisplayName("체크아웃: 계약 ①, 폴리오 닫기, 퇴실 시각, 호실 청소 필요, 퇴실 정비 작업(미배정), 영수증")
    void checkOut_zeroBalance_closesAll() throws Exception {
        String json = checkOut(reservationId, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CHECKED_OUT"))
                .andExpect(jsonPath("$.data.version").value(6))
                .andExpect(jsonPath("$.data.roomNo").value("7201"))
                .andExpect(jsonPath("$.data.checkedOutAt").isNotEmpty())
                .andExpect(jsonPath("$.data.receipt.folioId").value(folioId))
                .andExpect(jsonPath("$.data.receipt.hotelName").value("호텔 싸피"))
                .andExpect(jsonPath("$.data.receipt.guestName").value("한지우"))
                .andExpect(jsonPath("$.data.receipt.roomNos[0]").value("7201"))
                .andExpect(jsonPath("$.data.receipt.nights").value(3))
                .andExpect(jsonPath("$.data.receipt.balance").value(0))
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<String>>read(json, "$.data.receipt.items[*].label")).containsExactly(
                "예약 선결제 · 카드", "12.01 객실료", "12.02 객실료", "12.03 객실료", "미니바 (맥주 2)", "결제 · 카드");

        verify(salesContract).checkOut(new CheckOutCommand(reservationId, DEC_04, adminId, 5));
        Map<String, Object> folio = jdbcTemplate.queryForMap("SELECT status, closed_at FROM folio WHERE id = ?",
                folioId);
        assertThat(folio.get("status")).isEqualTo("CLOSED");
        assertThat(folio.get("closed_at")).isNotNull();
        assertThat(jdbcTemplate.queryForObject("SELECT checked_out_at FROM stay WHERE reservation_id = ?",
                Object.class, reservationId)).isNotNull();
        assertThat(hkStatus(roomId)).isEqualTo("DIRTY");
        Map<String, Object> task = jdbcTemplate.queryForMap("""
                SELECT status, assignee_id, business_date FROM housekeeping_task
                WHERE room_id = ? AND task_type = 'CHECKOUT'
                """, roomId);
        assertThat(task.get("status")).isEqualTo("UNASSIGNED");
        assertThat(task.get("assignee_id")).isNull();
        assertThat(task.get("business_date").toString()).isEqualTo("2026-12-04");
    }

    @Test
    @DisplayName("잔액이 남으면 422 O009와 잔액, 폴리오·호실·투숙 기록 그대로")
    void checkOut_balanceLeft_returns422() throws Exception {
        data.item(folioId, "INCIDENTAL", "MINIBAR", 30000, null, null, "2026-12-04", adminId);

        checkOut(reservationId, 5)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O009"))
                .andExpect(jsonPath("$.message").value("잔액이 30,000원 남아 있습니다."))
                .andExpect(jsonPath("$.data.balance").value(30000));

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM folio WHERE id = ?", String.class, folioId))
                .isEqualTo("OPEN");
        assertThat(jdbcTemplate.queryForObject("SELECT checked_out_at FROM stay WHERE reservation_id = ?",
                Object.class, reservationId)).isNull();
        assertThat(hkStatus(roomId)).isEqualTo("INSPECTED");
        assertThat(taskCount(roomId)).isZero();
    }

    @Test
    @DisplayName("같은 날 연박 정비: 미배정·배정됨은 SKIPPED(SUPERSEDED), 진행 중은 그대로")
    void checkOut_stayoverTasks_superseded() throws Exception {
        long housekeeper = data.user("checkout-hk", Role.HOUSEKEEPING);
        long unassigned = data.task(roomId, "STAYOVER", "2026-12-04", "UNASSIGNED", null, null);
        long assignedRoom = data.room("7202", STD, "INSPECTED");
        long assignedReservation = inHouse(assignedRoom);
        settledFolio(assignedReservation);
        long assigned = data.task(assignedRoom, "STAYOVER", "2026-12-04", "ASSIGNED", housekeeper, null);
        long busyRoom = data.room("7203", STD, "INSPECTED");
        long busyReservation = inHouse(busyRoom);
        settledFolio(busyReservation);
        long inProgress = data.task(busyRoom, "STAYOVER", "2026-12-04", "IN_PROGRESS", housekeeper, null);

        checkOut(reservationId, 5).andExpect(status().isOk());
        checkOut(assignedReservation, 5).andExpect(status().isOk());
        checkOut(busyReservation, 5).andExpect(status().isOk());

        assertThat(taskStatus(unassigned)).isEqualTo("SKIPPED/SUPERSEDED");
        assertThat(taskStatus(assigned)).isEqualTo("SKIPPED/SUPERSEDED");
        assertThat(taskStatus(inProgress)).isEqualTo("IN_PROGRESS/null");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM housekeeping_task WHERE room_id = ? AND task_type = 'CHECKOUT'",
                Integer.class, busyRoom)).isEqualTo(1);
    }

    @Test
    @DisplayName("객실을 옮긴 투숙: 마지막 배정 호실만 청소 필요, 영수증에 두 호실")
    void checkOut_movedRoom_dirtiesLastRoom() throws Exception {
        long firstRoom = data.room("7204", STD, "INSPECTED");
        long lastRoom = data.room("7205", STD, "INSPECTED");
        long id = data.reservation(guestId, "IN_HOUSE", "2026-12-01", "2026-12-04");
        views.put(id, view(id));
        data.assignment(id, firstRoom, "2026-12-01", "2026-12-03");
        data.assignment(id, lastRoom, "2026-12-03", "2026-12-04");
        data.stay(id, adminId, "2026-12-01T15:00:00+09:00", null);
        settledFolio(id);

        String json = checkOut(id, 5)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomNo").value("7205"))
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<String>>read(json, "$.data.receipt.roomNos")).containsExactly("7204", "7205");

        assertThat(hkStatus(lastRoom)).isEqualTo("DIRTY");
        assertThat(hkStatus(firstRoom)).isEqualTo("INSPECTED");
        assertThat(taskCount(firstRoom)).isZero();
    }

    @Test
    @DisplayName("예약·입력 오류: 투숙 중 아님 409 S001, 예약 없음 404, 버전 없음 400, 하우스키핑 403")
    void checkOut_invalidRequest_rejects() throws Exception {
        views.put(reservationId, FrontDeskTestData.view(reservationId, guestId, "한지우", "CONFIRMED", STD, STD,
                "2026-12-01", "2026-12-04", 5));
        checkOut(reservationId, 5)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("S001"));
        checkOut(Long.MAX_VALUE, 5).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/reservations/{id}/check-out", reservationId).session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("version"));
        mockMvc.perform(post("/api/reservations/{id}/check-out", reservationId)
                        .session(data.login("checkout-hk-user", Role.HOUSEKEEPING))
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"version\": 5 }"))
                .andExpect(status().isForbidden());

        verify(salesContract, never()).checkOut(any());
    }

    @Test
    @DisplayName("일 마감 실행 기록이 잠겨 있으면 409 C006, 폴리오 그대로")
    void checkOut_nightAuditRunning_returns409() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO night_audit_run (business_date, trigger_type, status, run_by, started_at, attempt_count)
                VALUES (DATE '2026-12-04', 'MANUAL', 'RUNNING', ?, now(), 1)
                ON CONFLICT (business_date) DO NOTHING
                """, adminId);
        try (Connection auditConnection = dataSource.getConnection()) {
            auditConnection.setAutoCommit(false);
            try (Statement statement = auditConnection.createStatement()) {
                statement.execute("SELECT id FROM night_audit_run WHERE business_date = DATE '2026-12-04' "
                        + "FOR UPDATE NOWAIT");
            }

            checkOut(reservationId, 5)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("C006"));

            auditConnection.rollback();
        } finally {
            jdbcTemplate.update("DELETE FROM night_audit_run WHERE business_date = DATE '2026-12-04'");
        }
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM folio WHERE id = ?", String.class, folioId))
                .isEqualTo("OPEN");
    }

    @Test
    @DisplayName("같은 예약 동시 체크아웃 5건: 1건만 성공, 나머지 409 S001, 퇴실 정비 1건")
    void checkOut_concurrent_onlyOneSucceeds() throws Exception {
        List<Callable<MockHttpServletResponse>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            tasks.add(() -> checkOut(reservationId, 5).andReturn().getResponse());
        }

        List<MockHttpServletResponse> responses = concurrently(tasks);

        assertThat(responses).filteredOn(response -> response.getStatus() == 200).hasSize(1);
        assertThat(responses).filteredOn(response -> response.getStatus() != 200)
                .allSatisfy(response -> {
                    assertThat(response.getStatus()).isEqualTo(409);
                    assertThat(code(response)).isEqualTo("S001");
                });
        assertThat(taskCount(roomId)).isEqualTo(1);
    }

    @Test
    @DisplayName("체크아웃과 결제 입력 동시: 둘 중 하나만 성공, 닫힌 폴리오의 잔액은 늘 0")
    void checkOut_concurrentWithPayment_neverClosesWithBalance() throws Exception {
        for (int round = 0; round < 5; round++) {
            long room = data.room("73" + "%02d".formatted(round), STD, "INSPECTED");
            long id = inHouse(room);
            long folio = settledFolio(id);

            List<MockHttpServletResponse> responses = concurrently(List.of(
                    () -> checkOut(id, 5).andReturn().getResponse(),
                    () -> mockMvc.perform(post("/api/folios/{id}/payments", folio).session(admin)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{ \"method\": \"CARD\", \"amount\": 10000 }"))
                            .andReturn().getResponse()));

            assertThat(responses).filteredOn(response -> response.getStatus() == 200).hasSize(1);
            Map<String, Object> state = jdbcTemplate.queryForMap("""
                    SELECT f.status, COALESCE(SUM(i.amount), 0) AS balance
                    FROM folio f LEFT JOIN folio_item i ON i.folio_id = f.id
                    WHERE f.id = ? GROUP BY f.status
                    """, folio);
            if ("CLOSED".equals(state.get("status"))) {
                assertThat(((Number) state.get("balance")).longValue()).isZero();
            }
        }
    }

    @Test
    @DisplayName("영수증: 체크아웃한 예약만, 되돌린 항목은 adjusted, 조정은 '조정 · 사유'. 아니면 422 O020, 없으면 404")
    void findReceipt_checkedOutOnly() throws Exception {
        long minibar = data.item(folioId, "INCIDENTAL", "MINIBAR", 8000, null, null, "2026-12-04", adminId);
        data.item(folioId, "ADJUSTMENT", "ADJUSTMENT", -8000, null, null, "2026-12-04", minibar, "정정", adminId);

        receipt(folioId)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O020"));

        views.put(reservationId, FrontDeskTestData.view(reservationId, guestId, "한지우", "CHECKED_OUT", STD, STD,
                "2026-12-01", "2026-12-04", 6));
        receipt(folioId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(8))
                .andExpect(jsonPath("$.data.items[6].label").value("미니바"))
                .andExpect(jsonPath("$.data.items[6].adjusted").value(true))
                .andExpect(jsonPath("$.data.items[7].label").value("조정 · 정정"))
                .andExpect(jsonPath("$.data.items[7].amount").value(-8000))
                .andExpect(jsonPath("$.data.balance").value(0))
                .andExpect(jsonPath("$.data.issuedAt").isNotEmpty());

        receipt(Long.MAX_VALUE).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("청소 작업 제약(V200): 건너뜀은 담당자 없어도 되고, 배정됨은 담당자 필수")
    void housekeepingTaskConstraint_allowsUnassignedSkip() {
        jdbcTemplate.update("""
                INSERT INTO housekeeping_task (room_id, task_type, business_date, status, skip_reason,
                                               created_at, version)
                VALUES (?, 'STAYOVER', DATE '2026-12-05', 'SKIPPED', 'SUPERSEDED', now(), 0)
                """, roomId);

        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO housekeeping_task (room_id, task_type, business_date, status, created_at, version)
                VALUES (?, 'STAYOVER', DATE '2026-12-06', 'ASSIGNED', now(), 0)
                """, roomId)).isInstanceOf(DataIntegrityViolationException.class);
    }

    // 투숙 중 예약: 12/01~12/04(오늘 퇴실), 배정과 투숙 기록 포함
    private long inHouse(long room) {
        long id = data.reservation(guestId, "IN_HOUSE", "2026-12-01", "2026-12-04");
        views.put(id, view(id));
        data.assignment(id, room, "2026-12-01", "2026-12-04");
        data.stay(id, adminId, "2026-12-01T15:00:00+09:00", null);
        return id;
    }

    // 잔액 0: 선결제 507,000 = 객실료 3박 + 미니바, 미니바는 결제로
    private long settledFolio(long id) {
        long folio = data.folio(id, 200000L);
        data.item(folio, "PAYMENT", "PREPAID", -507000, "CARD", null, "2026-11-25", adminId);
        data.item(folio, "ROOM_CHARGE", "ROOM", 169000, null, "2026-12-01", "2026-12-01", adminId);
        data.item(folio, "ROOM_CHARGE", "ROOM", 169000, null, "2026-12-02", "2026-12-02", adminId);
        data.item(folio, "ROOM_CHARGE", "ROOM", 169000, null, "2026-12-03", "2026-12-03", adminId);
        data.item(folio, "INCIDENTAL", "MINIBAR", 12000, null, null, "2026-12-03", null, "맥주 2", adminId);
        data.item(folio, "PAYMENT", "PAYMENT", -12000, "CARD", null, "2026-12-04", adminId);
        return folio;
    }

    private ReservationView view(long id) {
        return FrontDeskTestData.view(id, guestId, "한지우", "IN_HOUSE", STD, STD, "2026-12-01", "2026-12-04", 5);
    }

    private ResultActions checkOut(long id, int version) throws Exception {
        return mockMvc.perform(post("/api/reservations/{id}/check-out", id).session(admin)
                .contentType(MediaType.APPLICATION_JSON).content("{ \"version\": %d }".formatted(version)));
    }

    private ResultActions receipt(long id) throws Exception {
        return mockMvc.perform(get("/api/folios/{id}/receipt", id).session(admin));
    }

    private String hkStatus(long room) {
        return jdbcTemplate.queryForObject("SELECT hk_status FROM room WHERE id = ?", String.class, room);
    }

    private int taskCount(long room) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM housekeeping_task WHERE room_id = ?",
                Integer.class, room);
    }

    private String taskStatus(long taskId) {
        return jdbcTemplate.queryForObject("SELECT status || '/' || COALESCE(skip_reason, 'null') "
                + "FROM housekeeping_task WHERE id = ?", String.class, taskId);
    }

    private static List<MockHttpServletResponse> concurrently(List<Callable<MockHttpServletResponse>> tasks)
            throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
            for (Callable<MockHttpServletResponse> task : tasks) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<MockHttpServletResponse> responses = new ArrayList<>();
            for (Future<MockHttpServletResponse> future : futures) {
                responses.add(future.get());
            }
            return responses;
        } finally {
            executor.shutdownNow();
        }
    }

    private static String code(MockHttpServletResponse response) throws Exception {
        return JsonPath.read(response.getContentAsString(), "$.code");
    }
}
