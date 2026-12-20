package com.ssafy.hotelpms.operations.assignment;

import static com.ssafy.hotelpms.operations.assignment.AssignmentTestData.DLX;
import static com.ssafy.hotelpms.operations.assignment.AssignmentTestData.STD;
import static com.ssafy.hotelpms.operations.assignment.AssignmentTestData.STE;
import static com.ssafy.hotelpms.operations.assignment.AssignmentTestData.SUP;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCount;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minidev.json.JSONArray;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RoomCandidateApiTest {

    private static final LocalDate DEC_05 = LocalDate.parse("2026-12-05");
    private static final LocalDate DEC_06 = LocalDate.parse("2026-12-06");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    AssignmentTestData data;
    MockHttpSession admin;
    Map<Long, ReservationView> views;
    long guestId;
    long reservationId;

    @BeforeEach
    void setUp() {
        data = new AssignmentTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("assign-candidate-admin", Role.ADMIN);
        views = new HashMap<>();
        doAnswer(invocation -> ((Collection<?>) invocation.getArgument(0)).stream()
                .map(views::get)
                .filter(Objects::nonNull)
                .toList())
                .when(salesContract).findReservations(anyCollection());

        guestId = data.guest("김민지");
        reservationId = data.reservation(guestId, "CONFIRMED", STD, "2026-12-05", "2026-12-07");
        views.put(reservationId, AssignmentTestData.view(reservationId, guestId, "CONFIRMED", STD, STD,
                "2026-12-05", "2026-12-07", 2, 0, 3));
    }

    @Test
    @DisplayName("도착 전: 처음 예약한 타입 후보, 준비된 호실 먼저, 사용 안 함·지금 배정·다른 타입 제외")
    void findCandidates_assignMode_listsSameTypeRooms() throws Exception {
        data.room("8001", STD, "CLEAN");
        data.room("8101", STD, "INSPECTED");
        data.room("8102", STD, "DIRTY");
        data.room("8103", STD, "INSPECTED", false);
        data.room("8201", SUP, "INSPECTED");
        long currentRoomId = data.room("8111", STD, "INSPECTED");
        data.assignment(reservationId, currentRoomId, "2026-12-05", "2026-12-07");

        String json = candidates()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mode").value("ASSIGN"))
                .andExpect(jsonPath("$.data.fromDate").value("2026-12-05"))
                .andExpect(jsonPath("$.data.toDate").value("2026-12-07"))
                .andExpect(jsonPath("$.data.reservation.guestName").value("김민지"))
                .andExpect(jsonPath("$.data.reservation.nights").value(2))
                .andExpect(jsonPath("$.data.reservation.eta").value("02:00"))
                .andExpect(jsonPath("$.data.reservation.arrivalAt").value("2026-12-06T02:00:00+09:00"))
                .andExpect(jsonPath("$.data.reservation.currentRoomId").value(currentRoomId))
                .andExpect(jsonPath("$.data.reservation.currentRoomNo").value("8111"))
                .andExpect(jsonPath("$.data.reservation.version").value(3))
                .andExpect(jsonPath("$.data.sameType.roomTypeCode").value("STD"))
                .andReturn().getResponse().getContentAsString();

        assertThat(testRoomNos(json, "$.data.sameType.rooms[*].roomNo")).containsExactly("8001", "8101", "8102");
        assertThat(testRoomNos(json, "$.data.sameType.unavailable[*].roomNo")).isEmpty();
        assertThat(readList(json, "$.data.sameType.rooms[?(@.roomNo == '8102')].ready")).containsExactly(false);
        assertThat(readList(json, "$.data.sameType.rooms[?(@.roomNo == '8001')].features[0]"))
                .containsExactly("HIGH_FLOOR");
    }

    @Test
    @DisplayName("배정할 수 없는 호실: 다른 예약 배정, 투숙 중, 고장(마지막 고장일)")
    void findCandidates_blockedRooms_listedAsUnavailable() throws Exception {
        long assignedRoom = data.room("8104", STD, "INSPECTED");
        long inHouseRoom = data.room("8105", STD, "DIRTY");
        long brokenRoom = data.room("8106", STD, "INSPECTED");
        long otherGuest = data.guest("이서준");
        long confirmedOther = otherReservation(otherGuest, "CONFIRMED", "2026-12-06", "2026-12-08");
        long inHouseOther = otherReservation(otherGuest, "IN_HOUSE", "2026-12-03", "2026-12-06");
        data.assignment(confirmedOther, assignedRoom, "2026-12-06", "2026-12-08");
        data.assignment(inHouseOther, inHouseRoom, "2026-12-03", "2026-12-06");
        data.outOfOrder(brokenRoom, "2026-12-06", "2026-12-06");

        String json = candidates().andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(testRoomNos(json, "$.data.sameType.rooms[*].roomNo")).isEmpty();
        assertThat(testRoomNos(json, "$.data.sameType.unavailable[*].roomNo"))
                .containsExactly("8104", "8105", "8106");
        assertThat(readList(json, "$.data.sameType.unavailable[?(@.roomNo == '8104')].reason"))
                .containsExactly("ASSIGNED");
        assertThat(readList(json, "$.data.sameType.unavailable[?(@.roomNo == '8104')].reservationNo"))
                .containsExactly("R-ASG-" + confirmedOther);
        assertThat(readList(json, "$.data.sameType.unavailable[?(@.roomNo == '8104')].guestName"))
                .containsExactly("이서준");
        assertThat(readList(json, "$.data.sameType.unavailable[?(@.roomNo == '8105')].reason"))
                .containsExactly("IN_HOUSE");
        assertThat(readList(json, "$.data.sameType.unavailable[?(@.roomNo == '8106')].reason"))
                .containsExactly("OUT_OF_ORDER");
        assertThat(readList(json, "$.data.sameType.unavailable[?(@.roomNo == '8106')].outOfOrderEndDate"))
                .containsExactly("2026-12-06");
    }

    @Test
    @DisplayName("반개구간 경계: 체크인일에 끝나는 배정, 전날 끝나는 고장, 체크아웃일에 시작하는 배정·고장은 후보")
    void findCandidates_boundaryDates_stayAvailable() throws Exception {
        long endsOnCheckIn = data.room("8107", STD, "INSPECTED");
        long oooBefore = data.room("8108", STD, "INSPECTED");
        long oooOnCheckOut = data.room("8109", STD, "INSPECTED");
        long startsOnCheckOut = data.room("8110", STD, "INSPECTED");
        long otherGuest = data.guest("박지훈");
        long before = otherReservation(otherGuest, "IN_HOUSE", "2026-12-03", "2026-12-05");
        long after = otherReservation(otherGuest, "CONFIRMED", "2026-12-07", "2026-12-09");
        data.assignment(before, endsOnCheckIn, "2026-12-03", "2026-12-05");
        data.assignment(after, startsOnCheckOut, "2026-12-07", "2026-12-09");
        data.outOfOrder(oooBefore, "2026-12-03", "2026-12-04");
        data.outOfOrder(oooOnCheckOut, "2026-12-07", "2026-12-08");

        String json = candidates().andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(testRoomNos(json, "$.data.sameType.rooms[*].roomNo"))
                .containsExactly("8107", "8108", "8109", "8110");
        assertThat(testRoomNos(json, "$.data.sameType.unavailable[*].roomNo")).isEmpty();
    }

    @Test
    @DisplayName("청소 진행: 담당자 순서·완료 예상, 미배정 작업은 담당 없음. 제안 호실 표시(고친 호실 우선)")
    void findCandidates_housekeepingAndProposals_shown() throws Exception {
        long first = data.room("8001", STD, "CLEANING");
        long second = data.room("8101", STD, "DIRTY");
        long unassigned = data.room("8102", STD, "DIRTY");
        long housekeeper = data.user("assign-hk1", Role.HOUSEKEEPING);
        long secondTask = data.task(second, "ASSIGNED", housekeeper, 1);
        data.task(first, "IN_PROGRESS", housekeeper, null);
        data.task(unassigned, "UNASSIGNED", null, null);

        long otherGuest = data.guest("최유나");
        long other = otherReservation(otherGuest, "CONFIRMED", "2026-12-05", "2026-12-06");
        long third = otherReservation(otherGuest, "CONFIRMED", "2026-12-05", "2026-12-06");
        data.roomAssignProposal(reservationId, guestId, second, null);
        long otherProposal = data.roomAssignProposal(other, otherGuest, first, null);
        long approvedProposal = data.roomAssignProposal(third, otherGuest, first, unassigned);

        String json = candidates().andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(readList(json, "$.data.sameType.rooms[?(@.roomNo == '8101')].housekeeping.taskId"))
                .containsExactly((int) secondTask);
        assertThat(readList(json, "$.data.sameType.rooms[?(@.roomNo == '8101')].housekeeping.assigneeName"))
                .containsExactly("assign-hk1");
        assertThat(readList(json, "$.data.sameType.rooms[?(@.roomNo == '8101')].housekeeping.queuePosition"))
                .containsExactly(2);
        assertThat(readList(json, "$.data.sameType.rooms[?(@.roomNo == '8001')].housekeeping.queuePosition"))
                .containsExactly(1);
        assertThat(readList(json, "$.data.sameType.rooms[?(@.roomNo == '8101')].housekeeping.expectedDoneAt"))
                .doesNotContainNull();
        assertThat(readList(json, "$.data.sameType.rooms[?(@.roomNo == '8102')].housekeeping.status"))
                .containsExactly("UNASSIGNED");
        assertThat(readList(json, "$.data.sameType.rooms[?(@.roomNo == '8102')].housekeeping.assigneeName"))
                .containsExactly((Object) null);
        assertThat(readList(json, "$.data.sameType.rooms[?(@.roomNo == '8101')].proposedForThis"))
                .containsExactly(true);
        assertThat(readList(json, "$.data.sameType.rooms[?(@.roomNo == '8001')].proposedForOthers[*].proposalId"))
                .containsExactly((int) otherProposal);
        assertThat(readList(json, "$.data.sameType.rooms[?(@.roomNo == '8001')].proposedForOthers[*].guestName"))
                .containsExactly("최유나");
        assertThat(readList(json, "$.data.sameType.rooms[?(@.roomNo == '8102')].proposedForOthers[*].proposalId"))
                .containsExactly((int) approvedProposal);
    }

    @Test
    @DisplayName("상위 타입: 순위 순, 최대 인원이 예약 인원보다 작으면 제외, 남은 수 0이면 호실 없음")
    void findCandidates_upperTypes_filteredByOccupancyAndRemaining() throws Exception {
        views.put(reservationId, AssignmentTestData.view(reservationId, guestId, "CONFIRMED", STD, STD,
                "2026-12-05", "2026-12-07", 3, 1, 3));
        data.room("8201", SUP, "INSPECTED");
        data.room("8301", DLX, "DIRTY");
        data.room("8302", DLX, "INSPECTED");
        data.room("8401", STE, "INSPECTED");
        doReturn(List.of(new RoomCount(DEC_05, 12, 0, 10), new RoomCount(DEC_06, 12, 1, 10)))
                .when(salesContract).findCounts(DLX, DEC_05, DEC_06);
        doReturn(List.of(new RoomCount(DEC_05, 4, 0, 3), new RoomCount(DEC_06, 4, 0, 4)))
                .when(salesContract).findCounts(STE, DEC_05, DEC_06);

        String json = candidates().andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(upperCodes(json)).containsExactly("DLX", "STE");
        assertThat(readList(json, "$.data.upperTypes[?(@.roomTypeCode == 'DLX')].remaining")).containsExactly(1);
        assertThat(readList(json, "$.data.upperTypes[?(@.roomTypeCode == 'DLX')].maxOccupancy"))
                .containsExactly(4);
        assertThat(testRoomNos(json, "$.data.upperTypes[?(@.roomTypeCode == 'DLX')].rooms[*].roomNo"))
                .containsExactly("8302", "8301");
        assertThat(readList(json, "$.data.upperTypes[?(@.roomTypeCode == 'STE')].remaining")).containsExactly(0);
        assertThat(testRoomNos(json, "$.data.upperTypes[?(@.roomTypeCode == 'STE')].rooms[*].roomNo")).isEmpty();
        int upperRooms = readList(json, "$.data.upperTypes[*].rooms[*].roomId").size();
        assertThat((Integer) JsonPath.read(json, "$.data.upperTypeCount")).isEqualTo(upperRooms);
    }

    @Test
    @DisplayName("업그레이드된 예약: 같은 타입 탭은 처음 예약한 타입, 현재 타입 호실은 남은 수와 관계없이 후보")
    void findCandidates_upgradedReservation_keepsCurrentTypeRooms() throws Exception {
        views.put(reservationId, AssignmentTestData.view(reservationId, guestId, "CONFIRMED", STD, SUP,
                "2026-12-05", "2026-12-07", 2, 0, 3));
        long currentRoomId = data.room("8211", SUP, "INSPECTED");
        data.assignment(reservationId, currentRoomId, "2026-12-05", "2026-12-07");
        data.room("8201", SUP, "INSPECTED");
        data.room("8101", STD, "INSPECTED");

        String json = candidates()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reservation.roomTypeCode").value("SUP"))
                .andExpect(jsonPath("$.data.reservation.bookedRoomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data.sameType.roomTypeCode").value("STD"))
                .andReturn().getResponse().getContentAsString();

        assertThat(testRoomNos(json, "$.data.sameType.rooms[*].roomNo")).containsExactly("8101");
        assertThat(readList(json, "$.data.upperTypes[?(@.roomTypeCode == 'SUP')].remaining")).containsExactly(0);
        assertThat(testRoomNos(json, "$.data.upperTypes[?(@.roomTypeCode == 'SUP')].rooms[*].roomNo"))
                .containsExactly("8201");
    }

    @Test
    @DisplayName("하위 타입 호실은 어느 목록에도 없음")
    void findCandidates_lowerType_hidden() throws Exception {
        views.put(reservationId, AssignmentTestData.view(reservationId, guestId, "CONFIRMED", SUP, SUP,
                "2026-12-05", "2026-12-07", 2, 0, 3));
        data.room("8101", STD, "INSPECTED");
        data.room("8201", SUP, "INSPECTED");

        String json = candidates().andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(upperCodes(json)).containsExactly("DLX", "STE");
        assertThat(testRoomNos(json, "$..roomNo")).doesNotContain("8101");
        assertThat(testRoomNos(json, "$.data.sameType.rooms[*].roomNo")).containsExactly("8201");
    }

    @Test
    @DisplayName("투숙 중: 영업일부터 현재 타입, 청소 미완료는 NOT_READY")
    void findCandidates_moveMode_excludesNotReady() throws Exception {
        views.put(reservationId, AssignmentTestData.view(reservationId, guestId, "IN_HOUSE", STD, STD,
                "2026-12-03", "2026-12-06", 2, 0, 5));
        long currentRoomId = data.room("8111", STD, "DIRTY");
        data.assignment(reservationId, currentRoomId, "2026-12-03", "2026-12-06");
        data.room("8101", STD, "INSPECTED");
        data.room("8102", STD, "DIRTY");

        String json = candidates()
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mode").value("MOVE"))
                .andExpect(jsonPath("$.data.fromDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.reservation.currentRoomNo").value("8111"))
                .andReturn().getResponse().getContentAsString();

        assertThat(testRoomNos(json, "$.data.sameType.rooms[*].roomNo")).containsExactly("8101");
        assertThat(readList(json, "$.data.sameType.unavailable[?(@.roomNo == '8102')].reason"))
                .containsExactly("NOT_READY");
        assertThat(readList(json, "$.data.sameType.unavailable[?(@.roomNo == '8102')].hkStatus"))
                .containsExactly("DIRTY");
    }

    @Test
    @DisplayName("도착 전·투숙 중이 아니면 409 S001, 예약이 없으면 404")
    void findCandidates_invalidReservation_rejects() throws Exception {
        views.put(reservationId, AssignmentTestData.view(reservationId, guestId, "CHECKED_OUT", STD, STD,
                "2026-12-01", "2026-12-04", 2, 0, 5));
        candidates()
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("S001"));

        views.clear();
        candidates()
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    @DisplayName("하우스키핑은 403")
    void findCandidates_housekeeping_returns403() throws Exception {
        mockMvc.perform(get("/api/reservations/{id}/room-candidates", reservationId)
                        .session(data.login("assign-candidate-hk", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden());
    }

    private long otherReservation(long otherGuestId, String status, String checkIn, String checkOut) {
        long id = data.reservation(otherGuestId, status, STD, checkIn, checkOut);
        views.put(id, AssignmentTestData.view(id, otherGuestId, status, STD, STD, checkIn, checkOut, 2, 0, 0));
        return id;
    }

    private ResultActions candidates() throws Exception {
        return mockMvc.perform(get("/api/reservations/{id}/room-candidates", reservationId).session(admin));
    }

    // 다른 테스트가 남긴 타입(순위 90 이상)을 빼고 기본 4타입만
    private static List<String> upperCodes(String json) {
        return readList(json, "$.data.upperTypes[*].roomTypeCode").stream()
                .map(String::valueOf)
                .filter(List.of("STD", "SUP", "DLX", "STE")::contains)
                .toList();
    }

    // 다른 테스트가 남긴 호실을 빼고 이 테스트 호실(80~89층)만
    private static List<String> testRoomNos(String json, String path) {
        return readList(json, path).stream()
                .map(String::valueOf)
                .filter(roomNo -> roomNo.length() == 4 && roomNo.startsWith("8"))
                .toList();
    }

    private static List<Object> readList(String json, String path) {
        JSONArray values = JsonPath.read(json, path);
        return new ArrayList<>(values);
    }
}
