package com.ssafy.hotelpms.operations.frontdesk;

import static com.ssafy.hotelpms.operations.frontdesk.FrontDeskTestData.DLX;
import static com.ssafy.hotelpms.operations.frontdesk.FrontDeskTestData.STD;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.OverbookingCase;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalDate;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FrontDeskArrivalApiTest {

    private static final LocalDate DEC_04 = LocalDate.parse("2026-12-04");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    FrontDeskTestData data;
    MockHttpSession admin;
    long adminId;
    List<ReservationView> frontDesk;

    @BeforeEach
    void setUp() {
        data = new FrontDeskTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("arrival-admin", Role.ADMIN);
        adminId = data.user("arrival-admin", Role.ADMIN);
        frontDesk = new ArrayList<>();
        doAnswer(invocation -> List.copyOf(frontDesk)).when(salesContract).findFrontDesk(DEC_04);
        doReturn(List.of()).when(salesContract).countStays(anyCollection());
        doReturn(List.of()).when(salesContract).findOpenOverbookings();
    }

    @Test
    @DisplayName("도착 목록: 오늘 도착이 없으면 빈 배열")
    void arrivals_none_emptyArray() throws Exception {
        arrivals().andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    @DisplayName("도착 목록: 예약·게스트·호실 값, 가린 연락처, 재방문, 준비된 호실")
    void arrivals_basic_fields() throws Exception {
        long guestId = data.guest("김민지", "KIM MINJI");
        long reservationId = arrival(guestId, "김민지", "CONFIRMED", LocalTime.of(13, 0), "2026-12-06");
        long roomId = data.room("7101", STD, "INSPECTED");
        data.assignment(reservationId, roomId, "2026-12-04", "2026-12-06");
        doReturn(List.of(new GuestStayCount(guestId, 2, LocalDate.parse("2026-10-01"))))
                .when(salesContract).countStays(anyCollection());

        arrivals().andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].reservationId").value(reservationId))
                .andExpect(jsonPath("$.data[0].reservationNo").value("R-FRT-" + reservationId))
                .andExpect(jsonPath("$.data[0].status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data[0].source").value("FRONT"))
                .andExpect(jsonPath("$.data[0].eta").value("13:00"))
                .andExpect(jsonPath("$.data[0].arrivalAt").value("2026-12-04T13:00:00+09:00"))
                .andExpect(jsonPath("$.data[0].guestId").value(guestId))
                .andExpect(jsonPath("$.data[0].guestName").value("김민지"))
                .andExpect(jsonPath("$.data[0].nameCheckNeeded").value(false))
                .andExpect(jsonPath("$.data[0].guestPhone").value(not(data.phone(guestId))))
                .andExpect(jsonPath("$.data[0].guestPhone").value(endsWith(data.phone(guestId).substring(
                        data.phone(guestId).length() - 4))))
                .andExpect(jsonPath("$.data[0].visitCount").value(2))
                .andExpect(jsonPath("$.data[0].roomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data[0].bookedRoomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data[0].specialRequest").value("고층 희망"))
                .andExpect(jsonPath("$.data[0].room.roomId").value(roomId))
                .andExpect(jsonPath("$.data[0].room.roomNo").value("7101"))
                .andExpect(jsonPath("$.data[0].room.hkStatus").value("INSPECTED"))
                .andExpect(jsonPath("$.data[0].room.ready").value(true))
                .andExpect(jsonPath("$.data[0].room.previousGuestStaying").value(false))
                .andExpect(jsonPath("$.data[0].room.housekeeping").value(nullValue()))
                .andExpect(jsonPath("$.data[0].suggestedRoom").value(nullValue()))
                .andExpect(jsonPath("$.data[0].overbookingAffected").value(false))
                .andExpect(jsonPath("$.data[0].overbookingCaseId").value(nullValue()))
                .andExpect(jsonPath("$.data[0].checkedInAt").value(nullValue()))
                .andExpect(jsonPath("$.data[0].earlyCheckIn").value(nullValue()));
    }

    @Test
    @DisplayName("도착 목록: 체크인일 = 영업일인 CONFIRMED·IN_HOUSE만. 출발·연박 투숙 중은 빠짐")
    void arrivals_filtersByCheckInDateAndStatus() throws Exception {
        long guestId = data.guest("김민지", null);
        long arrivalId = arrival(guestId, "김민지", "CONFIRMED", LocalTime.of(13, 0), "2026-12-06");
        long stayingId = data.reservation(guestId, "IN_HOUSE", "2026-12-02", "2026-12-06");
        frontDesk.add(view(stayingId, guestId, "김민지", "IN_HOUSE", "2026-12-02", "2026-12-06", null));
        long departingId = data.reservation(guestId, "CHECKED_OUT", "2026-12-01", "2026-12-04");
        frontDesk.add(view(departingId, guestId, "김민지", "CHECKED_OUT", "2026-12-01", "2026-12-04", null));

        arrivals().andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].reservationId").value(arrivalId))
                .andExpect(jsonPath("$.data[0].room").value(nullValue()));
    }

    @Test
    @DisplayName("도착 목록: 도착 일시 순(06:00 전 ETA는 다음 날 새벽, 미정은 맨 아래), 체크인 완료는 체크인 시각 순으로 뒤에")
    void arrivals_order() throws Exception {
        long guestId = data.guest("김민지", null);
        long unknown = arrival(guestId, "김민지", "CONFIRMED", null, "2026-12-05");
        long lateNight = arrival(guestId, "김민지", "CONFIRMED", LocalTime.of(1, 30), "2026-12-05");
        long evening = arrival(guestId, "김민지", "CONFIRMED", LocalTime.of(18, 0), "2026-12-05");
        long noon = arrival(guestId, "김민지", "CONFIRMED", LocalTime.of(12, 0), "2026-12-05");
        long checkedInLate = arrival(guestId, "김민지", "IN_HOUSE", LocalTime.of(9, 0), "2026-12-05");
        data.stay(checkedInLate, adminId, "2026-12-04T14:00:00+09:00", null);
        long checkedInEarly = arrival(guestId, "김민지", "IN_HOUSE", LocalTime.of(20, 0), "2026-12-05");
        data.stay(checkedInEarly, adminId, "2026-12-04T11:00:00+09:00", null);
        jdbcTemplate.update("UPDATE stay SET early_check_in = true WHERE reservation_id = ?", checkedInEarly);

        arrivals().andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].reservationId", contains((int) noon, (int) evening,
                        (int) lateNight, (int) unknown, (int) checkedInEarly, (int) checkedInLate)))
                .andExpect(jsonPath("$.data[2].arrivalAt").value("2026-12-05T01:30:00+09:00"))
                .andExpect(jsonPath("$.data[3].arrivalAt").value(nullValue()))
                .andExpect(jsonPath("$.data[4].checkedInAt").value("2026-12-04T11:00:00+09:00"))
                .andExpect(jsonPath("$.data[4].earlyCheckIn").value(true))
                .andExpect(jsonPath("$.data[5].earlyCheckIn").value(false));
    }

    @Test
    @DisplayName("도착 목록: 예약 때 받은 이름이 다르면 이름 확인 필요. 체크인 완료 행은 false")
    void arrivals_nameCheckNeeded() throws Exception {
        long guestId = data.guest("김민지", "KIM MINJI");
        long differentName = arrival(guestId, "박서연", "CONFIRMED", LocalTime.of(13, 0), "2026-12-05");
        long sameEnglishName = arrival(guestId, "kim  minji", "CONFIRMED", LocalTime.of(14, 0), "2026-12-05");
        long checkedIn = arrival(guestId, "박서연", "IN_HOUSE", LocalTime.of(10, 0), "2026-12-05");
        data.stay(checkedIn, adminId, "2026-12-04T15:00:00+09:00", null);

        arrivals().andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].reservationId").value(differentName))
                .andExpect(jsonPath("$.data[0].bookedGuestName").value("박서연"))
                .andExpect(jsonPath("$.data[0].nameCheckNeeded").value(true))
                .andExpect(jsonPath("$.data[1].reservationId").value(sameEnglishName))
                .andExpect(jsonPath("$.data[1].nameCheckNeeded").value(false))
                .andExpect(jsonPath("$.data[2].reservationId").value(checkedIn))
                .andExpect(jsonPath("$.data[2].nameCheckNeeded").value(false));
    }

    @Test
    @DisplayName("도착 목록: 오늘 퇴실할 손님이 아직 체크아웃 전이면 이전 손님 퇴실 지연, 준비 안 됨")
    void arrivals_previousGuestStaying() throws Exception {
        long guestId = data.guest("김민지", null);
        long reservationId = arrival(guestId, "김민지", "CONFIRMED", LocalTime.of(15, 0), "2026-12-06");
        long roomId = data.room("7101", STD, "CLEAN");
        data.assignment(reservationId, roomId, "2026-12-04", "2026-12-06");
        long previousId = data.reservation(data.guest("이서준", null), "IN_HOUSE", "2026-12-02", "2026-12-04");
        data.assignment(previousId, roomId, "2026-12-02", "2026-12-04");
        data.stay(previousId, adminId, "2026-12-02T15:00:00+09:00", null);

        arrivals().andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].room.hkStatus").value("CLEAN"))
                .andExpect(jsonPath("$.data[0].room.previousGuestStaying").value(true))
                .andExpect(jsonPath("$.data[0].room.ready").value(false))
                .andExpect(jsonPath("$.data[0].suggestedRoom").value(nullValue()));
    }

    @Test
    @DisplayName("도착 목록: 청소 담당·순서·완료 예상, 완료 예상이 도착보다 늦으면 같은 타입 준비된 호실 추천")
    void arrivals_housekeepingAndSuggestedRoom() throws Exception {
        long housekeeperId = data.user("arrival-hk", Role.HOUSEKEEPING);
        long guestId = data.guest("김민지", null);
        long reservationId = arrival(guestId, "김민지", "CONFIRMED", LocalTime.of(13, 0), "2026-12-06");
        long dirtyRoomId = data.room("7501", STD, "DIRTY");
        data.assignment(reservationId, dirtyRoomId, "2026-12-04", "2026-12-06");
        long taskId = data.task(dirtyRoomId, "CHECKOUT", "2026-12-04", "ASSIGNED", housekeeperId, null);

        data.room("7102", STD, "DIRTY");
        long outOfOrderRoomId = data.room("7103", STD, "INSPECTED");
        jdbcTemplate.update("""
                INSERT INTO room_out_of_order (room_id, start_date, end_date, reason, created_at)
                VALUES (?, DATE '2026-12-05', DATE '2026-12-05', '테스트 고장', now())
                """, outOfOrderRoomId);
        long takenRoomId = data.room("7104", STD, "CLEAN");
        long otherId = data.reservation(data.guest("이서준", null), "CONFIRMED", "2026-12-05", "2026-12-07");
        data.assignment(otherId, takenRoomId, "2026-12-05", "2026-12-07");
        long leavingRoomId = data.room("7105", STD, "CLEAN");
        long leavingId = data.reservation(data.guest("박서연", null), "IN_HOUSE", "2026-12-03", "2026-12-04");
        data.assignment(leavingId, leavingRoomId, "2026-12-03", "2026-12-04");
        data.stay(leavingId, adminId, "2026-12-03T15:00:00+09:00", null);
        data.room("7106", DLX, "INSPECTED");
        long freeRoomId = data.room("7201", STD, "CLEAN");
        data.room("7301", STD, "INSPECTED");

        arrivals().andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].room.roomNo").value("7501"))
                .andExpect(jsonPath("$.data[0].room.ready").value(false))
                .andExpect(jsonPath("$.data[0].room.housekeeping.taskId").value(taskId))
                .andExpect(jsonPath("$.data[0].room.housekeeping.status").value("ASSIGNED"))
                .andExpect(jsonPath("$.data[0].room.housekeeping.assigneeName").value("arrival-hk"))
                .andExpect(jsonPath("$.data[0].room.housekeeping.queuePosition").value(1))
                .andExpect(jsonPath("$.data[0].room.housekeeping.expectedDoneAt").value(not(nullValue())))
                .andExpect(jsonPath("$.data[0].suggestedRoom.roomId").value(freeRoomId))
                .andExpect(jsonPath("$.data[0].suggestedRoom.roomNo").value("7201"));

        // 도착 미정이면 완료 예상과 비교할 수 없어 추천하지 않음
        frontDesk.replaceAll(view -> withEta(view, null));
        arrivals().andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].suggestedRoom").value(nullValue()));
    }

    @Test
    @DisplayName("도착 목록: 청소 미배정이면 완료 예상이 없어 추천. 도착이 이른 예약부터 고르고 한 호실을 두 행에 추천하지 않음. 청소 완료면 추천 없음")
    void arrivals_suggestedRoom_unassignedTaskAndNoDuplicate() throws Exception {
        long guestId = data.guest("김민지", null);
        long first = arrival(guestId, "김민지", "CONFIRMED", LocalTime.of(13, 0), "2026-12-05");
        long second = arrival(guestId, "김민지", "CONFIRMED", LocalTime.of(14, 0), "2026-12-05");
        long cleanAssigned = arrival(guestId, "김민지", "CONFIRMED", LocalTime.of(16, 0), "2026-12-05");
        long firstRoomId = data.room("7501", STD, "DIRTY");
        data.assignment(first, firstRoomId, "2026-12-04", "2026-12-05");
        data.task(firstRoomId, "CHECKOUT", "2026-12-04", "UNASSIGNED", null, null);
        data.assignment(second, data.room("7502", STD, "CLEANING"), "2026-12-04", "2026-12-05");
        data.assignment(cleanAssigned, data.room("7504", STD, "CLEAN"), "2026-12-04", "2026-12-05");
        data.room("7101", STD, "CLEAN");
        data.room("7102", STD, "INSPECTED");

        arrivals().andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].reservationId").value(first))
                .andExpect(jsonPath("$.data[0].room.housekeeping.status").value("UNASSIGNED"))
                .andExpect(jsonPath("$.data[0].room.housekeeping.expectedDoneAt").value(nullValue()))
                .andExpect(jsonPath("$.data[0].suggestedRoom.roomNo").value("7101"))
                .andExpect(jsonPath("$.data[1].suggestedRoom.roomNo").value("7102"))
                .andExpect(jsonPath("$.data[2].reservationId").value(cleanAssigned))
                .andExpect(jsonPath("$.data[2].suggestedRoom").value(nullValue()));

        // 첫 예약이 도착 미정으로 바뀌면 맨 뒤로 가고 다음 순서 호실을 받음
        frontDesk.replaceAll(view -> view.reservationId() == first ? withEta(view, null) : view);
        arrivals().andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].reservationId").value(second))
                .andExpect(jsonPath("$.data[0].suggestedRoom.roomNo").value("7101"))
                .andExpect(jsonPath("$.data[2].reservationId").value(first))
                .andExpect(jsonPath("$.data[2].suggestedRoom.roomNo").value("7102"));
    }

    @Test
    @DisplayName("도착 목록: 미배정이고 머무는 날짜·타입에 OPEN 오버부킹 건이 있으면 영향 표시(가장 이른 건). 배정됐거나 다른 타입이면 없음")
    void arrivals_overbookingAffected() throws Exception {
        long guestId = data.guest("김민지", null);
        long unassigned = arrival(guestId, "김민지", "CONFIRMED", LocalTime.of(13, 0), "2026-12-06");
        long assigned = arrival(guestId, "김민지", "CONFIRMED", LocalTime.of(14, 0), "2026-12-06");
        data.assignment(assigned, data.room("7101", STD, "CLEAN"), "2026-12-04", "2026-12-06");
        long otherType = data.reservation(guestId, "CONFIRMED", "2026-12-04", "2026-12-06");
        frontDesk.add(new ReservationView(otherType, "R-FRT-" + otherType, "CONFIRMED", "MOCK_OTA", "SL-1", guestId,
                "김민지", DLX, DLX, "FLEX", DEC_04, LocalDate.parse("2026-12-06"), 2, 0, null, LocalTime.of(15, 0),
                "FREE_CANCEL", 300000, 0));
        doReturn(List.of(
                new OverbookingCase(12, LocalDate.parse("2026-12-05"), "STD", 1, "OPEN"),
                new OverbookingCase(11, LocalDate.parse("2026-12-04"), "STD", 2, "OPEN"),
                new OverbookingCase(13, LocalDate.parse("2026-12-06"), "STD", 1, "OPEN")))
                .when(salesContract).findOpenOverbookings();

        arrivals().andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].reservationId").value(unassigned))
                .andExpect(jsonPath("$.data[0].overbookingAffected").value(true))
                .andExpect(jsonPath("$.data[0].overbookingCaseId").value(11))
                .andExpect(jsonPath("$.data[1].reservationId").value(assigned))
                .andExpect(jsonPath("$.data[1].overbookingAffected").value(false))
                .andExpect(jsonPath("$.data[2].reservationId").value(otherType))
                .andExpect(jsonPath("$.data[2].source").value("MOCK_OTA"))
                .andExpect(jsonPath("$.data[2].otaReservationNo").value("SL-1"))
                .andExpect(jsonPath("$.data[2].overbookingAffected").value(false));
    }

    @Test
    @DisplayName("도착 목록: 하우스키핑 권한은 403")
    void arrivals_housekeeping_forbidden() throws Exception {
        mockMvc.perform(get("/api/front-desk/arrivals").session(data.login("arrival-hk2", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden());
    }

    private long arrival(long guestId, String bookedName, String status, LocalTime eta, String checkOut) {
        long reservationId = data.reservation(guestId, status, "2026-12-04", checkOut);
        frontDesk.add(view(reservationId, guestId, bookedName, status, "2026-12-04", checkOut, eta));
        return reservationId;
    }

    private static ReservationView view(long reservationId, long guestId, String bookedName, String status,
            String checkIn, String checkOut, LocalTime eta) {
        return withEta(FrontDeskTestData.view(reservationId, guestId, bookedName, status, STD, STD, checkIn,
                checkOut, 0), eta);
    }

    private static ReservationView withEta(ReservationView view, LocalTime eta) {
        return new ReservationView(view.reservationId(), view.reservationNo(), view.status(), view.source(),
                view.otaReservationNo(), view.guestId(), view.bookedGuestName(), view.bookedRoomTypeId(),
                view.roomTypeId(), view.ratePlanCode(), view.checkInDate(), view.checkOutDate(), view.adults(),
                view.children(), view.specialRequest(), eta, view.cancelPolicy(), view.totalAmount(),
                view.version());
    }

    private ResultActions arrivals() throws Exception {
        return mockMvc.perform(get("/api/front-desk/arrivals").session(admin));
    }
}
