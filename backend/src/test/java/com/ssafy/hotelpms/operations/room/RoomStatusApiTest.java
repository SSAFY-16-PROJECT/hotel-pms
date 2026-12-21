package com.ssafy.hotelpms.operations.room;

import static com.ssafy.hotelpms.operations.housekeeping.HousekeepingTestData.DEC_04;
import static com.ssafy.hotelpms.operations.housekeeping.HousekeepingTestData.DLX;
import static com.ssafy.hotelpms.operations.housekeeping.HousekeepingTestData.STD;
import static com.ssafy.hotelpms.operations.housekeeping.HousekeepingTestData.view;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.housekeeping.HousekeepingTestData;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// OP-50 객실 상태. 영업일 12/4, 체크인 15:00, 체크아웃 11:00
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RoomStatusApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    HousekeepingTestData data;
    MockHttpSession admin;
    List<ReservationView> frontDesk;

    @BeforeEach
    void setUp() {
        data = new HousekeepingTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("status-admin", Role.ADMIN);
        frontDesk = new ArrayList<>();
        doAnswer(invocation -> List.copyOf(frontDesk)).when(salesContract).findFrontDesk(DEC_04);
    }

    @Test
    @DisplayName("화면 코드: 고장 > 투숙 중(OC·OD) > 빈 방(VI·VC·VD). 사용 안 함 호실은 빠지고 개수·판매 가능 수에 반영")
    void statusCodes_andCounts() throws Exception {
        data.room("5101", STD, "INSPECTED");
        data.room("5102", STD, "CLEAN");
        data.room("5103", STD, "DIRTY");
        data.room("5104", STD, "CLEANING");
        long occupiedDirty = data.room("5105", STD, "DIRTY");
        long occupiedClean = data.room("5106", STD, "CLEAN");
        long broken = data.room("5107", STD, "INSPECTED");
        long brokenLater = data.room("5108", DLX, "INSPECTED");
        data.deactivate(data.room("5109", STD, "DIRTY"));
        inHouse(occupiedDirty, "2026-12-03", "2026-12-06");
        inHouse(occupiedClean, "2026-12-02", "2026-12-05");
        long oooId = data.outOfOrder(broken, "2026-12-03", "2026-12-05", "에어컨 고장");
        data.outOfOrder(brokenLater, "2026-12-06", "2026-12-07", "배수 공사");

        roomStatus().andExpect(jsonPath("$.data.businessDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.totalRooms").value(8))
                .andExpect(jsonPath("$.data.sellableRooms").value(7))
                .andExpect(jsonPath("$.data.rooms[*].roomNo").value(not(hasItem("5109"))))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5101')].statusCode").value(contains("VI")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5102')].statusCode").value(contains("VC")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5103')].statusCode").value(contains("VD")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5104')].statusCode").value(contains("VD")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5105')].statusCode").value(contains("OD")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5106')].statusCode").value(contains("OC")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5107')].statusCode").value(contains("OOO")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5107')].outOfOrder.id").value(contains((int) oooId)))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5107')].outOfOrder.reason")
                        .value(contains("에어컨 고장")))
                // 앞으로 잡힌 고장은 보이되 코드는 그대로
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5108')].statusCode").value(contains("VI")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5108')].outOfOrder.startDate")
                        .value(contains("2026-12-06")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5108')].roomTypeCode").value(contains("DLX")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5105')].inHouse.guestName").value(contains("투숙객")))
                .andExpect(jsonPath("$.data.counts.all").value(8))
                .andExpect(jsonPath("$.data.counts.VI").value(2))
                .andExpect(jsonPath("$.data.counts.VC").value(1))
                .andExpect(jsonPath("$.data.counts.VD").value(2))
                .andExpect(jsonPath("$.data.counts.OC").value(1))
                .andExpect(jsonPath("$.data.counts.OD").value(1))
                .andExpect(jsonPath("$.data.counts.OOO").value(1))
                .andExpect(jsonPath("$.data.counts.outOfOrder").value(1))
                // 5103·5104·5105, 고장 제외
                .andExpect(jsonPath("$.data.counts.needsCleaning").value(3));
    }

    @Test
    @DisplayName("호실 순서: 층 내림차순, 같은 층은 호실 번호 오름차순")
    void rooms_order() throws Exception {
        data.room("5202", STD, "DIRTY");
        data.room("5101", STD, "DIRTY");
        data.room("5201", STD, "DIRTY");

        roomStatus().andExpect(jsonPath("$.data.rooms[*].roomNo").value(contains("5201", "5202", "5101")));
    }

    @Test
    @DisplayName("오늘 도착: 청소가 안 끝났거나 이전 손님이 아직 있으면 도착 객실 미준비. ETA가 없으면 체크인 시각")
    void arrival_notReady() throws Exception {
        long dirty = data.room("5101", STD, "DIRTY");
        long ready = data.room("5102", STD, "INSPECTED");
        long stillOccupied = data.room("5103", STD, "INSPECTED");
        arrival(dirty, LocalTime.of(13, 0));
        long readyArrival = arrival(ready, null);
        arrival(stillOccupied, LocalTime.of(2, 30));
        inHouse(stillOccupied, "2026-12-01", "2026-12-04");

        roomStatus().andExpect(jsonPath("$.data.counts.arrivalNotReady").value(2))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5101')].arrivalNotReady").value(contains(true)))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5101')].arrival.eta").value(contains("13:00")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5101')].arrival.arrivalAt")
                        .value(contains("2026-12-04T13:00:00+09:00")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5102')].arrivalNotReady").value(contains(false)))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5102')].arrival.reservationId")
                        .value(contains((int) readyArrival)))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5102')].arrival.reservationNo")
                        .value(contains("R-HK-" + readyArrival)))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5102')].arrival.guestName").value(contains("도착객")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5102')].arrival.eta").value(contains((Object) null)))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5102')].arrival.arrivalAt")
                        .value(contains("2026-12-04T15:00:00+09:00")))
                // 06:00 전 ETA는 다음 날 새벽 도착
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5103')].arrival.arrivalAt")
                        .value(contains("2026-12-05T02:30:00+09:00")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5103')].arrivalNotReady").value(contains(true)))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5103')].statusCode").value(contains("OC")));
    }

    @Test
    @DisplayName("투숙 중: 오늘 출발이면 마지막 밤 호실, 체크아웃 시각이 지나면 퇴실 지연")
    void inHouse_lateDeparture() throws Exception {
        long leaving = data.room("5101", STD, "DIRTY");
        long staying = data.room("5102", STD, "DIRTY");
        long leavingId = inHouse(leaving, "2026-12-01", "2026-12-04");
        inHouse(staying, "2026-12-03", "2026-12-06");

        roomStatus().andExpect(jsonPath("$.data.counts.lateDeparture").value(1))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5101')].lateDeparture").value(contains(true)))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5101')].statusCode").value(contains("OD")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5101')].inHouse.reservationId")
                        .value(contains((int) leavingId)))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5101')].inHouse.checkOutDate")
                        .value(contains("2026-12-04")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5101')].inHouse.checkOutDueAt")
                        .value(contains("2026-12-04T11:00:00+09:00")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5102')].lateDeparture").value(contains(false)));
    }

    @Test
    @DisplayName("청소 작업: 호실마다 진행 중 → 배정됨 → 미배정 하나. 미배정 수, 직원별 남은 청소(배정됨·진행 중)")
    void tasks_andStaff() throws Exception {
        long park = data.user("status-hk-park", "박미숙", Role.HOUSEKEEPING);
        long lee = data.user("status-hk-lee", "이정은", Role.HOUSEKEEPING);
        long room1 = data.room("5101", STD, "CLEANING");
        long room2 = data.room("5102", STD, "DIRTY");
        long room3 = data.room("5103", STD, "DIRTY");
        long room4 = data.room("5104", STD, "CLEAN");
        data.task(room1, "STAYOVER", "2026-12-04", "ASSIGNED", lee);
        long inProgress = data.task(room1, "CHECKOUT", "2026-12-04", "IN_PROGRESS", park);
        data.task(room2, "CHECKOUT", "2026-12-04", "UNASSIGNED", null);
        long assigned = data.task(room3, "STAYOVER", "2026-12-04", "ASSIGNED", park);
        data.task(room4, "CHECKOUT", "2026-12-04", "DONE", lee);
        data.task(room4, "CHECKOUT", "2026-12-03", "UNASSIGNED", null);

        roomStatus().andExpect(jsonPath("$.data.unassignedTaskCount").value(1))
                .andExpect(jsonPath("$.data.staff[?(@.userId == " + park + ")].name").value(contains("박미숙")))
                .andExpect(jsonPath("$.data.staff[?(@.userId == " + park + ")].remainingCount").value(contains(2)))
                .andExpect(jsonPath("$.data.staff[?(@.userId == " + lee + ")].remainingCount").value(contains(1)))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5101')].task.id").value(contains((int) inProgress)))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5101')].task.status").value(contains("IN_PROGRESS")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5101')].task.assigneeName").value(contains("박미숙")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5102')].task.status").value(contains("UNASSIGNED")))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5102')].task.assigneeId")
                        .value(contains((Object) null)))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5103')].task.id").value(contains((int) assigned)))
                .andExpect(jsonPath("$.data.rooms[?(@.roomNo == '5104')].task").value(contains((Object) null)));
    }

    @Test
    @DisplayName("하우스키핑 계정 403")
    void housekeeper_forbidden() throws Exception {
        mockMvc.perform(get("/api/rooms/status").session(data.login("status-hk", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }

    private ResultActions roomStatus() throws Exception {
        return mockMvc.perform(get("/api/rooms/status").session(admin)).andExpect(status().isOk());
    }

    private long arrival(long roomId, LocalTime eta) {
        long guestId = data.guest("도착객");
        long reservationId = data.reservation(guestId, "CONFIRMED", "2026-12-04", "2026-12-06");
        data.assignment(reservationId, roomId, "2026-12-04", "2026-12-06");
        frontDesk.add(view(reservationId, guestId, "CONFIRMED", "2026-12-04", "2026-12-06", eta));
        return reservationId;
    }

    private long inHouse(long roomId, String checkIn, String checkOut) {
        long guestId = data.guest("투숙객");
        long reservationId = data.reservation(guestId, "IN_HOUSE", checkIn, checkOut);
        data.assignment(reservationId, roomId, checkIn, checkOut);
        data.stay(reservationId);
        frontDesk.add(view(reservationId, guestId, "IN_HOUSE", checkIn, checkOut, null));
        return reservationId;
    }
}
