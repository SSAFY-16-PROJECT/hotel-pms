package com.ssafy.hotelpms.operations.assignment;

import static com.ssafy.hotelpms.operations.assignment.AssignmentTestData.DLX;
import static com.ssafy.hotelpms.operations.assignment.AssignmentTestData.STD;
import static com.ssafy.hotelpms.operations.assignment.AssignmentTestData.STE;
import static com.ssafy.hotelpms.operations.assignment.AssignmentTestData.SUP;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.RevertUpgradeCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.TouchCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.UpgradeCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.sales.SalesContractService;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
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
class RoomAssignmentApiTest {

    private static final LocalDate DEC_04 = LocalDate.parse("2026-12-04");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    AssignmentTestData data;
    MockHttpSession admin;
    long adminId;
    Map<Long, ReservationView> views;
    long guestId;
    long reservationId;
    long roomId;

    @BeforeEach
    void setUp() {
        data = new AssignmentTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("assign-admin", Role.ADMIN);
        adminId = data.user("assign-admin", Role.ADMIN);
        views = new ConcurrentHashMap<>();
        doAnswer(invocation -> ((Collection<?>) invocation.getArgument(0)).stream()
                .map(views::get)
                .filter(Objects::nonNull)
                .toList())
                .when(salesContract).findReservations(anyCollection());
        // 판매 쪽 대신: 버전 + 1한 요약
        doAnswer(invocation -> {
            TouchCommand command = invocation.getArgument(0);
            ReservationView view = views.get(command.reservationId());
            return AssignmentTestData.summary(view, view.roomTypeId(), view.version() + 1);
        }).when(salesContract).touchForAssignment(any());
        doAnswer(invocation -> {
            UpgradeCommand command = invocation.getArgument(0);
            ReservationView view = views.get(command.reservationId());
            return AssignmentTestData.summary(view, command.newRoomTypeId(), view.version() + 1);
        }).when(salesContract).upgrade(any());
        doAnswer(invocation -> {
            RevertUpgradeCommand command = invocation.getArgument(0);
            ReservationView view = views.get(command.reservationId());
            return AssignmentTestData.summary(view, view.bookedRoomTypeId(), view.version() + 1);
        }).when(salesContract).revertUpgrade(any());

        guestId = data.guest("김민지");
        reservationId = reservation(guestId, "CONFIRMED", STD, 2, 0);
        roomId = data.room("8101", STD, "DIRTY");
    }

    @Test
    @DisplayName("같은 타입 배정: [체크인, 체크아웃) 배정, 예약 버전 올림, 감사 로그 CREATE, 대기 중 배정 제안 만료")
    void assign_sameType_createsAssignment() throws Exception {
        long proposalId = data.roomAssignProposal(reservationId, guestId, roomId, null);
        long otherGuest = data.guest("최유나");
        long other = reservation(otherGuest, "CONFIRMED", STD, 2, 0);
        long otherProposal = data.roomAssignProposal(other, otherGuest, roomId, null);

        long assignmentId = longAt(assign(reservationId, roomId, 3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reservationId").value(reservationId))
                .andExpect(jsonPath("$.data.version").value(4))
                .andExpect(jsonPath("$.data.roomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data.bookedRoomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data.upgraded").value(false))
                .andExpect(jsonPath("$.data.typeChange").value("NONE"))
                .andExpect(jsonPath("$.data.assignment.roomNo").value("8101"))
                .andExpect(jsonPath("$.data.assignment.startDate").value("2026-12-05"))
                .andExpect(jsonPath("$.data.assignment.endDate").value("2026-12-07"))
                .andExpect(jsonPath("$.data.releasedAssignmentId").value(nullValue())), "$.data.assignment.assignmentId");

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT room_id, start_date, end_date, released_at, assigned_by FROM room_assignment WHERE id = ?",
                assignmentId);
        assertThat(row.get("room_id")).isEqualTo(roomId);
        assertThat(row.get("start_date").toString()).isEqualTo("2026-12-05");
        assertThat(row.get("end_date").toString()).isEqualTo("2026-12-07");
        assertThat(row.get("released_at")).isNull();
        assertThat(row.get("assigned_by")).isEqualTo(adminId);

        ArgumentCaptor<TouchCommand> touch = ArgumentCaptor.forClass(TouchCommand.class);
        verify(salesContract).touchForAssignment(touch.capture());
        assertThat(touch.getValue()).isEqualTo(
                new TouchCommand(reservationId, LocalDate.parse("2026-12-04"), adminId, 3));

        Map<String, Object> audit = audit("CREATE", assignmentId);
        assertThat(audit.get("actor_id")).isEqualTo(adminId);
        assertThat((String) audit.get("after")).contains("\"reservationId\": " + reservationId)
                .contains("\"roomNo\": \"8101\"");

        assertThat(data.proposalStatus(proposalId)).isEqualTo("EXPIRED");
        assertThat(data.proposalStatus(otherProposal)).isEqualTo("PROPOSED");
    }

    @Test
    @DisplayName("호실 변경(도착 전): 기존 배정은 해제 시각으로 무효, 새 배정, 감사 로그 RELEASE")
    void assign_reassign_releasesPrevious() throws Exception {
        long previousRoom = data.room("8102", STD, "INSPECTED");
        long previous = data.assignment(reservationId, previousRoom, "2026-12-05", "2026-12-07");

        assign(reservationId, roomId, 3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.releasedAssignmentId").value(previous));

        assertThat(jdbcTemplate.queryForObject("SELECT released_at FROM room_assignment WHERE id = ?",
                Object.class, previous)).isNotNull();
        assertThat(validRooms(reservationId)).containsExactly(roomId);
        Map<String, Object> audit = audit("RELEASE", previous);
        assertThat((String) audit.get("before")).contains("\"reservationId\": " + reservationId);
        assertThat((String) audit.get("after")).contains("\"releasedAt\"");
    }

    @Test
    @DisplayName("업그레이드: 상위 타입 호실이면 계약 ② upgrade, 한 단계 제한 없음(STD → STE)")
    void assign_higherType_upgrades() throws Exception {
        long suite = data.room("8401", STE, "INSPECTED");

        assign(reservationId, suite, 3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.typeChange").value("UPGRADE"))
                .andExpect(jsonPath("$.data.roomTypeCode").value("STE"))
                .andExpect(jsonPath("$.data.bookedRoomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data.upgraded").value(true))
                .andExpect(jsonPath("$.data.version").value(4));

        verify(salesContract).upgrade(new UpgradeCommand(reservationId, STE, DEC_04, adminId, 3));
        verify(salesContract, never()).touchForAssignment(any());
        verify(salesContract, never()).revertUpgrade(any());
        assertThat(validRooms(reservationId)).containsExactly(suite);
    }

    @Test
    @DisplayName("되돌리기: 업그레이드된 예약을 처음 예약한 타입 호실로 다시 배정하면 revertUpgrade, 기존 배정 해제")
    void assign_bookedTypeAfterUpgrade_reverts() throws Exception {
        upgradedToSup();
        long supRoom = data.room("8201", SUP, "INSPECTED");
        long previous = data.assignment(reservationId, supRoom, "2026-12-05", "2026-12-07");

        assign(reservationId, roomId, 3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.typeChange").value("REVERT"))
                .andExpect(jsonPath("$.data.roomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data.upgraded").value(false))
                .andExpect(jsonPath("$.data.releasedAssignmentId").value(previous));

        verify(salesContract).revertUpgrade(new RevertUpgradeCommand(reservationId, DEC_04, adminId, 3));
        assertThat(validRooms(reservationId)).containsExactly(roomId);
    }

    @Test
    @DisplayName("업그레이드된 예약: 같은 상위 타입 다른 호실은 버전만, 더 높은 타입은 다시 upgrade")
    void assign_upgradedReservation_changesByRoomType() throws Exception {
        upgradedToSup();
        long supRoom = data.room("8201", SUP, "INSPECTED");
        long deluxe = data.room("8301", DLX, "INSPECTED");

        assign(reservationId, supRoom, 3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.typeChange").value("NONE"))
                .andExpect(jsonPath("$.data.roomTypeCode").value("SUP"))
                .andExpect(jsonPath("$.data.upgraded").value(true));
        assign(reservationId, deluxe, 3)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.typeChange").value("UPGRADE"));

        verify(salesContract).touchForAssignment(any());
        verify(salesContract).upgrade(new UpgradeCommand(reservationId, DLX, DEC_04, adminId, 3));
        assertThat(validRooms(reservationId)).containsExactly(deluxe);
    }

    @Test
    @DisplayName("상위 타입 매진: 계약 ② 거부(S003)와 막힌 날짜를 그대로 돌려주고 기존 배정 유지")
    void assign_upgradeSoldOut_keepsAssignment() throws Exception {
        long previous = data.assignment(reservationId, roomId, "2026-12-05", "2026-12-07");
        long suite = data.room("8401", STE, "INSPECTED");
        doThrow(new CustomException(SalesRejection.NO_INVENTORY, "상위 타입에 남은 객실이 없습니다.",
                Map.of("dates", List.of("2026-12-06"))))
                .when(salesContract).upgrade(any());

        assign(reservationId, suite, 3)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("S003"))
                .andExpect(jsonPath("$.message").value("상위 타입에 남은 객실이 없습니다."))
                .andExpect(jsonPath("$.data.dates[0]").value("2026-12-06"));

        assertThat(validRooms(reservationId)).containsExactly(roomId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM audit_log WHERE target_type = 'ROOM_ASSIGNMENT' AND target_id = ?",
                Integer.class, previous)).isZero();
    }

    @Test
    @DisplayName("되돌리기 매진: 원래 타입이 다 팔렸으면 거부하고 업그레이드 배정 유지(UC-15 3e-1)")
    void assign_revertSoldOut_keepsUpgrade() throws Exception {
        upgradedToSup();
        long supRoom = data.room("8201", SUP, "INSPECTED");
        data.assignment(reservationId, supRoom, "2026-12-05", "2026-12-07");
        doThrow(new CustomException(SalesRejection.NO_INVENTORY, "원래 타입에 남은 객실이 없어 되돌릴 수 없습니다.",
                Map.of("dates", List.of("2026-12-05"))))
                .when(salesContract).revertUpgrade(any());

        assign(reservationId, roomId, 3)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("S003"))
                .andExpect(jsonPath("$.message").value("원래 타입에 남은 객실이 없어 되돌릴 수 없습니다."));

        assertThat(validRooms(reservationId)).containsExactly(supRoom);
    }

    @Test
    @DisplayName("반개구간 경계: 체크인일에 끝나는 배정, 체크아웃일에 시작하는 고장이 있어도 배정")
    void assign_boundaryDates_succeeds() throws Exception {
        long otherGuest = data.guest("박지훈");
        long before = reservation(otherGuest, "IN_HOUSE", STD, 2, 0);
        data.assignment(before, roomId, "2026-12-03", "2026-12-05");
        data.outOfOrder(roomId, "2026-12-07", "2026-12-08");

        assign(reservationId, roomId, 3).andExpect(status().isOk());

        assertThat(validRooms(reservationId)).containsExactly(roomId);
    }

    @Test
    @DisplayName("호실 검사 오류: O005 사용 안 함, O003 하위 타입, O004 최대 인원, O002 고장, O001 다른 배정")
    void assign_roomChecks_reject() throws Exception {
        long inactive = data.room("8102", STD, "INSPECTED", false);
        assign(reservationId, inactive, 3)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O005"));

        long supReservation = reservation(guestId, "CONFIRMED", SUP, 2, 0);
        assign(supReservation, roomId, 0)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O003"));

        long crowded = reservation(guestId, "CONFIRMED", STD, 3, 1);
        assign(crowded, roomId, 0)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O004"));

        long broken = data.room("8103", STD, "INSPECTED");
        data.outOfOrder(broken, "2026-12-06", "2026-12-06");
        assign(reservationId, broken, 3)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("O002"));

        long otherGuest = data.guest("이서준");
        long other = reservation(otherGuest, "CONFIRMED", STD, 2, 0);
        data.assignment(other, roomId, "2026-12-06", "2026-12-08");
        assign(reservationId, roomId, 3)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("O001"))
                .andExpect(jsonPath("$.message").value("방금 다른 예약에 배정된 호실입니다. 다른 호실을 선택하십시오."));

        verify(salesContract, never()).touchForAssignment(any());
        assertThat(validRooms(reservationId)).isEmpty();
    }

    @Test
    @DisplayName("예약·입력 오류: 도착 전이 아니면 409 S001, 호실 없음 404, 버전 없음 400")
    void assign_invalidRequest_rejects() throws Exception {
        long inHouse = reservation(guestId, "IN_HOUSE", STD, 2, 0);
        assign(inHouse, roomId, 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("S001"));

        assign(reservationId, Long.MAX_VALUE, 3)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));

        mockMvc.perform(put("/api/reservations/{id}/assignment", reservationId).session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"roomId\": %d }".formatted(roomId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[0].field").value("version"));

        verify(salesContract, never()).touchForAssignment(any());
    }

    @Test
    @DisplayName("하우스키핑은 403")
    void assign_housekeeping_returns403() throws Exception {
        mockMvc.perform(put("/api/reservations/{id}/assignment", reservationId)
                        .session(data.login("assign-hk", Role.HOUSEKEEPING))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"roomId\": %d, \"version\": 3 }".formatted(roomId)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("같은 호실에 다른 예약 5건 동시 배정: 1건만 성공, 나머지 409 O001")
    void assign_sameRoomConcurrently_onlyOneSucceeds() throws Exception {
        List<Long> reservations = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            reservations.add(reservation(data.guest("동시" + i), "CONFIRMED", STD, 2, 0));
        }

        List<MockHttpServletResponse> responses = concurrently(reservations.stream()
                .<Callable<MockHttpServletResponse>>map(id -> () -> assign(id, roomId, 0).andReturn().getResponse())
                .toList());

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsOnly(200, 409);
        assertThat(responses).filteredOn(response -> response.getStatus() == 200).hasSize(1);
        assertThat(responses).filteredOn(response -> response.getStatus() == 409)
                .allSatisfy(response -> assertThat(code(response)).isEqualTo("O001"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM room_assignment WHERE room_id = ? AND released_at IS NULL",
                Integer.class, roomId)).isEqualTo(1);
    }

    @Test
    @DisplayName("같은 예약을 서로 다른 호실로 동시 배정: 유효 배정은 1건, 실패는 409 C004")
    void assign_sameReservationConcurrently_keepsOneAssignment() throws Exception {
        List<Long> rooms = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            rooms.add(data.room("820" + i, STD, "INSPECTED"));
        }

        List<MockHttpServletResponse> responses = concurrently(rooms.stream()
                .<Callable<MockHttpServletResponse>>map(id -> () -> assign(reservationId, id, 3).andReturn().getResponse())
                .toList());

        assertThat(responses).filteredOn(response -> response.getStatus() == 200).isNotEmpty();
        assertThat(responses).filteredOn(response -> response.getStatus() != 200)
                .allSatisfy(response -> {
                    assertThat(response.getStatus()).isEqualTo(409);
                    assertThat(code(response)).isEqualTo("C004");
                });
        assertThat(validRooms(reservationId)).hasSize(1);
    }

    @Test
    @DisplayName("같은 호실·기간에 고장 등록과 배정이 동시에: 호실 잠금으로 하나만 성공")
    void assign_concurrentWithOutOfOrder_onlyOneSucceeds() throws Exception {
        for (int round = 0; round < 5; round++) {
            long room = data.room("83" + "%02d".formatted(round), STD, "INSPECTED");
            List<MockHttpServletResponse> responses = concurrently(List.of(
                    () -> assign(reservationId, room, 3).andReturn().getResponse(),
                    () -> mockMvc.perform(post("/api/rooms/{id}/out-of-order", room).session(admin)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("""
                                            { "startDate": "2026-12-06", "endDate": "2026-12-06", "reason": "누수" }
                                            """))
                            .andReturn().getResponse()));

            assertThat(responses).filteredOn(response -> response.getStatus() == 200).hasSize(1);
            int assignments = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM room_assignment WHERE room_id = ? AND released_at IS NULL",
                    Integer.class, room);
            int outOfOrders = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM room_out_of_order WHERE room_id = ? AND released_at IS NULL",
                    Integer.class, room);
            assertThat(assignments + outOfOrders).isEqualTo(1);
            jdbcTemplate.update("DELETE FROM room_assignment WHERE reservation_id = ?", reservationId);
        }
    }

    // 처음 예약 STD, 현재 SUP(업그레이드됨)
    private void upgradedToSup() {
        views.put(reservationId, AssignmentTestData.view(reservationId, guestId, "CONFIRMED", STD, SUP,
                "2026-12-05", "2026-12-07", 2, 0, 3));
    }

    private long reservation(long ownerId, String status, long roomTypeId, int adults, int children) {
        long id = data.reservation(ownerId, status, roomTypeId, "2026-12-05", "2026-12-07");
        views.put(id, AssignmentTestData.view(id, ownerId, status, roomTypeId, roomTypeId, "2026-12-05",
                "2026-12-07", adults, children, 3));
        return id;
    }

    private ResultActions assign(long id, long room, int version) throws Exception {
        return mockMvc.perform(put("/api/reservations/{id}/assignment", id).session(admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{ \"roomId\": %d, \"version\": %d }".formatted(room, version)));
    }

    private List<Long> validRooms(long id) {
        return jdbcTemplate.queryForList(
                "SELECT room_id FROM room_assignment WHERE reservation_id = ? AND released_at IS NULL",
                Long.class, id);
    }

    private Map<String, Object> audit(String action, long assignmentId) {
        return jdbcTemplate.queryForMap("""
                SELECT actor_id, before::text AS before, after::text AS after FROM audit_log
                WHERE target_type = 'ROOM_ASSIGNMENT' AND target_id = ? AND action = ?
                """, assignmentId, action);
    }

    private static List<MockHttpServletResponse> concurrently(List<Callable<MockHttpServletResponse>> tasks) throws Exception {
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

    private static String code(MockHttpServletResponse response) {
        try {
            return JsonPath.read(response.getContentAsString(), "$.code");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static long longAt(ResultActions actions, String path) throws Exception {
        Number value = JsonPath.read(actions.andReturn().getResponse().getContentAsString(), path);
        return value.longValue();
    }
}
