package com.ssafy.hotelpms.operations.assignment;

import static com.ssafy.hotelpms.operations.assignment.AssignmentTestData.DLX;
import static com.ssafy.hotelpms.operations.assignment.AssignmentTestData.STD;
import static com.ssafy.hotelpms.operations.assignment.AssignmentTestData.SUP;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.TouchCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.UpgradeCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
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
class RoomChangeApiTest {

    private static final LocalDate DEC_04 = LocalDate.parse("2026-12-04");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    RoomAssignmentRepository roomAssignmentRepository;

    @Autowired
    RoomRepository roomRepository;

    @MockitoSpyBean
    SalesContractService salesContract;

    AssignmentTestData data;
    MockHttpSession admin;
    long adminId;
    Map<Long, ReservationView> views;
    long guestId;
    long reservationId;
    long oldRoom;
    long newRoom;
    long oldAssignment;

    @BeforeEach
    void setUp() {
        data = new AssignmentTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("change-admin", Role.ADMIN);
        adminId = data.user("change-admin", Role.ADMIN);
        views = new ConcurrentHashMap<>();
        doAnswer(invocation -> ((Collection<?>) invocation.getArgument(0)).stream()
                .map(views::get)
                .filter(Objects::nonNull)
                .toList())
                .when(salesContract).findReservations(anyCollection());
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

        guestId = data.guest("오세린");
        oldRoom = data.room("8101", STD, "INSPECTED");
        newRoom = data.room("8102", STD, "CLEAN");
        reservationId = inHouse("2026-12-03", "2026-12-06", STD);
        oldAssignment = data.assignment(reservationId, oldRoom, "2026-12-03", "2026-12-06");
    }

    @AfterEach
    void tearDown() {
        data.resetBase();
    }

    @Test
    @DisplayName("같은 타입으로 변경: 옛 배정은 영업일에 끝, 새 배정은 체크아웃일까지, 옛 호실 청소 필요와 퇴실 정비, 감사 로그")
    void change_sameType_splitsAssignment() throws Exception {
        change(reservationId, newRoom, "GUEST_REQUEST", "소음")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(4))
                .andExpect(jsonPath("$.data.roomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data.upgraded").value(false))
                .andExpect(jsonPath("$.data.typeChange").value("NONE"))
                .andExpect(jsonPath("$.data.oldAssignment.assignmentId").value(oldAssignment))
                .andExpect(jsonPath("$.data.oldAssignment.roomNo").value("8101"))
                .andExpect(jsonPath("$.data.oldAssignment.endDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.oldAssignment.releasedAt").value(nullValue()))
                .andExpect(jsonPath("$.data.newAssignment.roomNo").value("8102"))
                .andExpect(jsonPath("$.data.newAssignment.startDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.newAssignment.endDate").value("2026-12-06"));

        verify(salesContract).touchForAssignment(new TouchCommand(reservationId, DEC_04, adminId, 3));
        verify(salesContract, never()).upgrade(any());
        assertThat(assignments(reservationId)).containsExactly(
                "8101 2026-12-03~2026-12-04", "8102 2026-12-04~2026-12-06");
        assertThat(hkStatus(oldRoom)).isEqualTo("DIRTY");
        assertThat(hkStatus(newRoom)).isEqualTo("CLEAN");
        assertThat(tasks(oldRoom)).containsExactly("CHECKOUT/UNASSIGNED");
        assertThat(tasks(newRoom)).isEmpty();

        Map<String, Object> audit = jdbcTemplate.queryForMap("""
                SELECT action, reason, before ->> 'endDate' AS before_end, after ->> 'endDate' AS after_end,
                       after ->> 'roomNo' AS room_no, after ->> 'startDate' AS start_date
                FROM audit_log WHERE target_type = 'ROOM_ASSIGNMENT' AND target_id = ?
                """, oldAssignment);
        assertThat(audit.get("action")).isEqualTo("UPDATE");
        assertThat(audit.get("reason")).isEqualTo("고객 요청 · 소음");
        assertThat(audit.get("before_end")).isEqualTo("2026-12-06");
        assertThat(audit.get("after_end")).isEqualTo("2026-12-04");
        assertThat(audit.get("room_no")).isEqualTo(roomNo(oldRoom));
        assertThat(audit.get("start_date")).isEqualTo("2026-12-03");
    }

    @Test
    @DisplayName("체크인 당일 변경: 옛 배정은 해제, 감사 로그 RELEASE")
    void change_checkInDay_releasesOld() throws Exception {
        long id = inHouse("2026-12-04", "2026-12-06", STD);
        long room = data.room("8103", STD, "INSPECTED");
        long assignment = data.assignment(id, room, "2026-12-04", "2026-12-06");

        change(id, newRoom, "OUT_OF_ORDER", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.oldAssignment.endDate").value("2026-12-06"))
                .andExpect(jsonPath("$.data.oldAssignment.releasedAt").isNotEmpty());

        assertThat(assignments(id)).containsExactly("8102 2026-12-04~2026-12-06");
        assertThat(hkStatus(room)).isEqualTo("DIRTY");
        assertThat(jdbcTemplate.queryForMap(
                "SELECT action, reason FROM audit_log WHERE target_type = 'ROOM_ASSIGNMENT' AND target_id = ?",
                assignment)).containsEntry("action", "RELEASE").containsEntry("reason", "고장");
    }

    @Test
    @DisplayName("같은 날 두 번 변경: 그날 들어간 배정만 해제하고 첫 배정은 그대로")
    void change_twiceSameDay_keepsFirstSegment() throws Exception {
        long third = data.room("8103", STD, "CLEAN");
        change(reservationId, newRoom, "GUEST_REQUEST", null).andExpect(status().isOk());
        change(reservationId, third, "GUEST_REQUEST", null).andExpect(status().isOk());

        assertThat(assignments(reservationId)).containsExactly(
                "8101 2026-12-03~2026-12-04", "8103 2026-12-04~2026-12-06");
        assertThat(hkStatus(newRoom)).isEqualTo("DIRTY");
    }

    @Test
    @DisplayName("상위 타입: 계약 ② upgrade. 매진이면 S003과 함께 배정, 호실, 작업 모두 그대로")
    void change_upperType_upgradesOrRollsBack() throws Exception {
        long superior = data.room("8201", SUP, "CLEAN");
        doThrow(new CustomException(SalesRejection.NO_INVENTORY, "상위 타입에 남은 객실이 없습니다."))
                .doAnswer(invocation -> AssignmentTestData.summary(views.get(reservationId), SUP, 4))
                .when(salesContract).upgrade(any());

        change(reservationId, superior, "GUEST_REQUEST", null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("S003"));
        assertThat(assignments(reservationId)).containsExactly("8101 2026-12-03~2026-12-06");
        assertThat(hkStatus(oldRoom)).isEqualTo("INSPECTED");
        assertThat(tasks(oldRoom)).isEmpty();

        change(reservationId, superior, "GUEST_REQUEST", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomTypeCode").value("SUP"))
                .andExpect(jsonPath("$.data.upgraded").value(true))
                .andExpect(jsonPath("$.data.typeChange").value("UPGRADE"));
        verify(salesContract, never()).touchForAssignment(any());
    }

    @Test
    @DisplayName("업그레이드된 투숙은 지금 타입보다 낮은 호실이면 O003")
    void change_belowCurrentType_rejected() throws Exception {
        long id = data.reservation(guestId, "IN_HOUSE", STD, "2026-12-03", "2026-12-06");
        views.put(id, AssignmentTestData.view(id, guestId, "IN_HOUSE", STD, DLX, "2026-12-03", "2026-12-06",
                2, 0, 3));
        data.assignment(id, data.room("8301", DLX, "CLEAN"), "2026-12-03", "2026-12-06");

        expectCode(change(id, newRoom, "GUEST_REQUEST", null), 422, "O003");
    }

    @Test
    @DisplayName("옮길 수 없는 호실: 청소 전 O018, 이전 손님 퇴실 전 O018, 다른 배정 O001, 고장 O002, 사용 안 함 O005")
    void change_unavailableRoom_rejected() throws Exception {
        long dirty = data.room("8103", STD, "DIRTY");
        change(reservationId, dirty, "GUEST_REQUEST", null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O018"))
                .andExpect(jsonPath("$.message")
                        .value("8103호 청소가 끝나지 않아 옮길 수 없습니다. 다른 호실을 고르십시오."));

        long leaving = data.room("8104", STD, "CLEAN");
        long leavingReservation = inHouse("2026-12-02", "2026-12-04", STD);
        data.assignment(leavingReservation, leaving, "2026-12-02", "2026-12-04");
        expectCode(change(reservationId, leaving, "GUEST_REQUEST", null), 422, "O018");

        long taken = data.room("8105", STD, "CLEAN");
        data.assignment(data.reservation(guestId, "CONFIRMED", STD, "2026-12-05", "2026-12-07"), taken,
                "2026-12-05", "2026-12-07");
        expectCode(change(reservationId, taken, "GUEST_REQUEST", null), 409, "O001");

        long broken = data.room("8106", STD, "CLEAN");
        data.outOfOrder(broken, "2026-12-05", "2026-12-05");
        expectCode(change(reservationId, broken, "GUEST_REQUEST", null), 409, "O002");

        expectCode(change(reservationId, data.room("8107", STD, "CLEAN", false), "GUEST_REQUEST", null), 422, "O005");

        verify(salesContract, never()).touchForAssignment(any());
        assertThat(assignments(reservationId)).containsExactly("8101 2026-12-03~2026-12-06");
    }

    @Test
    @DisplayName("입력 오류: 지금 호실과 같음, 기타인데 사유 없음, 모르는 사유는 C002")
    void change_invalidInput_rejected() throws Exception {
        change(reservationId, oldRoom, "GUEST_REQUEST", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("roomId"));
        change(reservationId, newRoom, "OTHER", " ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("reasonText"));
        change(reservationId, newRoom, "WRONG", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("reasonCode"));
    }

    @Test
    @DisplayName("오늘 퇴실 예정이면 변경과 후보 조회 모두 O019, 도착 전 예약은 S001, 없는 호실은 C003, 하우스키핑은 403")
    void change_invalidReservation_rejected() throws Exception {
        long dueOut = inHouse("2026-12-02", "2026-12-04", STD);
        data.assignment(dueOut, data.room("8103", STD, "CLEAN"), "2026-12-02", "2026-12-04");
        expectCode(change(dueOut, newRoom, "GUEST_REQUEST", null), 422, "O019");
        expectCode(mockMvc.perform(get("/api/reservations/{id}/room-candidates", dueOut).session(admin)), 422,
                "O019");

        long confirmed = data.reservation(guestId, "CONFIRMED", STD, "2026-12-04", "2026-12-06");
        views.put(confirmed, AssignmentTestData.view(confirmed, guestId, "CONFIRMED", STD, STD, "2026-12-04",
                "2026-12-06", 2, 0, 3));
        expectCode(change(confirmed, newRoom, "GUEST_REQUEST", null), 409, "S001");
        expectCode(change(reservationId, Long.MAX_VALUE, "GUEST_REQUEST", null), 404, "C003");

        admin = data.login("change-hk", Role.HOUSEKEEPING);
        change(reservationId, newRoom, "GUEST_REQUEST", null).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("옮긴 날 옛 호실은 비어 있는 호실로 읽고, 옮기지 않은 퇴실 예정 호실은 그대로 투숙 중")
    void change_oldRoom_isVacant() throws Exception {
        assertThat(roomRepository.existsFutureAssignment(oldRoom, DEC_04)).isTrue();
        change(reservationId, newRoom, "GUEST_REQUEST", null).andExpect(status().isOk());

        long dueOutRoom = data.room("8103", STD, "CLEAN");
        data.assignment(inHouse("2026-12-02", "2026-12-04", STD), dueOutRoom, "2026-12-02", "2026-12-04");

        assertThat(roomRepository.existsFutureAssignment(oldRoom, DEC_04)).isFalse();
        assertThat(roomRepository.existsFutureAssignment(dueOutRoom, DEC_04)).isTrue();
        assertThat(roomRepository.findRoomIdsWithFutureAssignment(DEC_04))
                .contains(newRoom, dueOutRoom).doesNotContain(oldRoom);
        assertThat(roomAssignmentRepository.findRoomIdsWithGuestLeaving(DEC_04))
                .contains(dueOutRoom).doesNotContain(oldRoom);
        assertThat(roomAssignmentRepository.isPreviousGuestStaying(oldRoom, 0, DEC_04)).isFalse();
        assertThat(roomAssignmentRepository.isPreviousGuestStaying(dueOutRoom, 0, DEC_04)).isTrue();
    }

    @Test
    @DisplayName("같은 날 다시 비운 호실: 끝난 퇴실 정비를 미배정으로 되돌리고 담당·순서·시각을 비움")
    void change_vacatedAgain_reopensCheckout() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO housekeeping_task (room_id, task_type, business_date, status, assignee_id, seq, started_at,
                                               done_at, created_at, version)
                VALUES (?, 'CHECKOUT', DATE '2026-12-04', 'DONE', ?, 1, now(), now(), now(), 2)
                """, oldRoom, adminId);

        change(reservationId, newRoom, "GUEST_REQUEST", null).andExpect(status().isOk());

        assertThat(hkStatus(oldRoom)).isEqualTo("DIRTY");
        assertThat(tasks(oldRoom)).containsExactly("CHECKOUT/UNASSIGNED");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM housekeeping_task
                WHERE room_id = ? AND assignee_id IS NULL AND seq IS NULL AND started_at IS NULL AND done_at IS NULL
                  AND version = 3
                """, Integer.class, oldRoom)).isEqualTo(1);
    }

    @Test
    @DisplayName("연박 정비는 SUPERSEDED, 이 예약의 객실 변경 제안만 만료")
    void change_supersedesStayover_expiresProposal() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO housekeeping_task (room_id, task_type, business_date, status, created_at, version)
                VALUES (?, 'STAYOVER', DATE '2026-12-04', 'UNASSIGNED', now(), 0)
                """, oldRoom);
        long mine = moveProposal(reservationId);
        long other = moveProposal(inHouse("2026-12-03", "2026-12-06", STD));

        change(reservationId, newRoom, "OTHER", "침구 문제").andExpect(status().isOk());

        assertThat(tasks(oldRoom)).containsExactlyInAnyOrder("STAYOVER/SKIPPED", "CHECKOUT/UNASSIGNED");
        assertThat(data.proposalStatus(mine)).isEqualTo("EXPIRED");
        assertThat(data.proposalStatus(other)).isEqualTo("PROPOSED");
    }

    private String roomNo(long roomId) {
        return jdbcTemplate.queryForObject("SELECT room_no FROM room WHERE id = ?", String.class, roomId);
    }

    private long inHouse(String checkIn, String checkOut, long roomTypeId) {
        long id = data.reservation(guestId, "IN_HOUSE", roomTypeId, checkIn, checkOut);
        views.put(id, AssignmentTestData.view(id, guestId, "IN_HOUSE", roomTypeId, roomTypeId, checkIn, checkOut,
                2, 0, 3));
        jdbcTemplate.update("""
                INSERT INTO stay (reservation_id, id_checked_at, checked_in_at, early_check_in, early_departure)
                VALUES (?, now(), now(), false, false)
                """, id);
        return id;
    }

    private long moveProposal(long id) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO ai_proposal (kind, source_feature, batch_id, target_type, target_id, payload, status,
                                         created_at)
                VALUES ('ROOM_MOVE', 'AI-3', gen_random_uuid(), 'RESERVATION', ?, '{}'::jsonb, 'PROPOSED', now())
                RETURNING id
                """, Long.class, id);
    }

    private ResultActions change(long id, long roomId, String reasonCode, String reasonText) throws Exception {
        return mockMvc.perform(post("/api/reservations/{id}/room-change", id).session(admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{ \"roomId\": %d, \"reasonCode\": \"%s\", \"reasonText\": %s, \"version\": 3 }"
                        .formatted(roomId, reasonCode, reasonText == null ? "null" : "\"" + reasonText + "\"")));
    }

    private static void expectCode(ResultActions actions, int status, String code) throws Exception {
        actions.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private List<String> assignments(long id) {
        return jdbcTemplate.queryForList("""
                SELECT r.room_no || ' ' || ra.start_date || '~' || ra.end_date
                FROM room_assignment ra JOIN room r ON r.id = ra.room_id
                WHERE ra.reservation_id = ? AND ra.released_at IS NULL ORDER BY ra.start_date
                """, String.class, id);
    }

    private String hkStatus(long roomId) {
        return jdbcTemplate.queryForObject("SELECT hk_status FROM room WHERE id = ?", String.class, roomId);
    }

    private List<String> tasks(long roomId) {
        return jdbcTemplate.queryForList(
                "SELECT task_type || '/' || status FROM housekeeping_task WHERE room_id = ?", String.class, roomId);
    }
}
