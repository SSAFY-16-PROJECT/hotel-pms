package com.ssafy.hotelpms.operations.frontdesk;

import static com.ssafy.hotelpms.operations.frontdesk.FrontDeskTestData.DLX;
import static com.ssafy.hotelpms.operations.frontdesk.FrontDeskTestData.STD;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCount;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.OverbookingCase;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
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

// OP-01. 영업일 12/4, 체크아웃 11:00. 실제 시계는 12/4보다 뒤라 퇴실 지연·영업일 밀림이 true로 나옴
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FrontDeskSummaryApiTest {

    private static final LocalDate DEC_04 = LocalDate.parse("2026-12-04");
    private static final LocalDate DEC_05 = LocalDate.parse("2026-12-05");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    FrontDeskTestData data;
    MockHttpSession admin;
    long guestId;
    List<ReservationView> frontDesk;
    List<ReservationView> staying;

    @BeforeEach
    void setUp() {
        data = new FrontDeskTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("summary-admin", Role.ADMIN);
        guestId = data.guest("SATO KEN", "SATO KEN");
        frontDesk = new ArrayList<>();
        staying = new ArrayList<>();
        doAnswer(invocation -> List.copyOf(frontDesk)).when(salesContract).findFrontDesk(DEC_04);
        doAnswer(invocation -> staying.stream()
                .filter(view -> !view.checkInDate().isAfter(invocation.getArgument(1))
                        && view.checkOutDate().isAfter(invocation.getArgument(0)))
                .toList())
                .when(salesContract).findStaying(any(), any());
        doReturn(List.of()).when(salesContract).findOpenOverbookings();
        doReturn(List.of()).when(salesContract).findCounts(anyLong(), any(), any());
    }

    @Test
    @DisplayName("요약: 탭별 건수·남은 수, 투숙 중, 퇴실 지연, 미배정 도착")
    void summary_counts() throws Exception {
        long assignedArrival = reservation("CONFIRMED", "2026-12-04", "2026-12-06", STD);
        data.assignment(assignedArrival, data.room("7101", STD, "CLEAN"), "2026-12-04", "2026-12-06");
        reservation("CONFIRMED", "2026-12-04", "2026-12-05", STD);
        reservation("CONFIRMED", "2026-12-04", "2026-12-05", STD);
        reservation("IN_HOUSE", "2026-12-04", "2026-12-05", STD);
        reservation("IN_HOUSE", "2026-12-02", "2026-12-04", STD);
        reservation("CHECKED_OUT", "2026-12-01", "2026-12-04", STD);
        reservation("IN_HOUSE", "2026-12-03", "2026-12-07", STD);

        summary().andExpect(status().isOk())
                .andExpect(jsonPath("$.data.businessDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.arrivals.total").value(4))
                .andExpect(jsonPath("$.data.arrivals.remaining").value(3))
                .andExpect(jsonPath("$.data.departures.total").value(2))
                .andExpect(jsonPath("$.data.departures.remaining").value(1))
                .andExpect(jsonPath("$.data.inHouse").value(3))
                .andExpect(jsonPath("$.data.lateCheckOuts").value(1))
                .andExpect(jsonPath("$.data.unassignedArrivals").value(2))
                .andExpect(jsonPath("$.data.openOverbookings").value(0))
                .andExpect(jsonPath("$.data.overbookingBands", hasSize(0)))
                .andExpect(jsonPath("$.data.nightAuditRunning").value(false))
                .andExpect(jsonPath("$.data.businessDateBehind").value(true));
    }

    @Test
    @DisplayName("요약: 점유는 영업일 밤 배정의 IN_HOUSE 호실(오늘 퇴실 제외), 판매 가능은 사용 중 − 영업일 고장")
    void summary_occupancy() throws Exception {
        long staying1 = reservation("IN_HOUSE", "2026-12-03", "2026-12-06", STD);
        data.assignment(staying1, data.room("7101", STD, "DIRTY"), "2026-12-03", "2026-12-06");
        long staying2 = reservation("IN_HOUSE", "2026-12-04", "2026-12-05", STD);
        data.assignment(staying2, data.room("7102", STD, "CLEAN"), "2026-12-04", "2026-12-05");
        long departing = reservation("IN_HOUSE", "2026-12-02", "2026-12-04", STD);
        data.assignment(departing, data.room("7103", STD, "DIRTY"), "2026-12-02", "2026-12-04");
        long outOfOrderRoomId = data.room("7104", STD, "DIRTY");
        jdbcTemplate.update("""
                INSERT INTO room_out_of_order (room_id, start_date, end_date, reason, created_at)
                VALUES (?, DATE '2026-12-03', DATE '2026-12-04', '테스트 고장', now())
                """, outOfOrderRoomId);
        int available = jdbcTemplate.queryForObject("""
                SELECT (SELECT count(*) FROM room WHERE active)
                     - (SELECT count(DISTINCT o.room_id) FROM room_out_of_order o JOIN room r ON r.id = o.room_id
                        WHERE r.active AND o.released_at IS NULL
                          AND o.start_date <= DATE '2026-12-04' AND o.end_date >= DATE '2026-12-04')
                """, Integer.class);

        summary().andExpect(status().isOk())
                .andExpect(jsonPath("$.data.occupancy.occupiedRooms").value(2))
                .andExpect(jsonPath("$.data.occupancy.availableRooms").value(available))
                .andExpect(jsonPath("$.data.occupancy.rate").value(BigDecimal.valueOf(2)
                        .divide(BigDecimal.valueOf(available), 4, RoundingMode.HALF_UP).doubleValue()));
    }

    @Test
    @DisplayName("요약: 경고 띠는 숙박일 ≥ 영업일인 OPEN 건마다 한 줄. 판매·실제 객실 수(계약 ③), 그날·그 타입 미배정 CONFIRMED 손님")
    void summary_overbookingBands() throws Exception {
        doReturn(List.of(
                new OverbookingCase(9, DEC_05, "STD", 1, "OPEN"),
                new OverbookingCase(7, DEC_04, "STD", 1, "OPEN"),
                new OverbookingCase(5, LocalDate.parse("2026-12-03"), "STD", 1, "OPEN")))
                .when(salesContract).findOpenOverbookings();
        doReturn(List.of(new RoomCount(DEC_04, 40, 1, 41))).when(salesContract).findCounts(STD, DEC_04, DEC_04);
        long unassigned = stayingReservation("CONFIRMED", "2026-12-04", "2026-12-05", STD);
        long assigned = stayingReservation("CONFIRMED", "2026-12-04", "2026-12-06", STD);
        data.assignment(assigned, data.room("7101", STD, "CLEAN"), "2026-12-04", "2026-12-06");
        stayingReservation("IN_HOUSE", "2026-12-03", "2026-12-05", STD);
        stayingReservation("CONFIRMED", "2026-12-04", "2026-12-05", DLX);
        long nextDay = stayingReservation("CONFIRMED", "2026-12-05", "2026-12-06", STD);

        summary().andExpect(status().isOk())
                .andExpect(jsonPath("$.data.openOverbookings").value(2))
                .andExpect(jsonPath("$.data.overbookingBands", hasSize(2)))
                .andExpect(jsonPath("$.data.overbookingBands[0].caseId").value(7))
                .andExpect(jsonPath("$.data.overbookingBands[0].stayDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.overbookingBands[0].roomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data.overbookingBands[0].overCount").value(1))
                .andExpect(jsonPath("$.data.overbookingBands[0].soldRooms").value(41))
                .andExpect(jsonPath("$.data.overbookingBands[0].actualRooms").value(39))
                .andExpect(jsonPath("$.data.overbookingBands[0].unassignedGuests", hasSize(1)))
                .andExpect(jsonPath("$.data.overbookingBands[0].unassignedGuests[0].reservationId").value(unassigned))
                .andExpect(jsonPath("$.data.overbookingBands[0].unassignedGuests[0].guestName").value("SATO KEN"))
                .andExpect(jsonPath("$.data.overbookingBands[1].caseId").value(9))
                .andExpect(jsonPath("$.data.overbookingBands[1].soldRooms").value(0))
                .andExpect(jsonPath("$.data.overbookingBands[1].actualRooms").value(0))
                .andExpect(jsonPath("$.data.overbookingBands[1].unassignedGuests[0].reservationId").value(nextDay));
    }

    @Test
    @DisplayName("요약: 대상 영업일이 오늘인 대기 중 객실 배정 제안 수")
    void summary_pendingRoomAssignProposals() throws Exception {
        int before = JsonPath.read(summary().andReturn().getResponse().getContentAsString(),
                "$.data.pendingRoomAssignProposals");
        long reservationId = data.reservation(guestId, "CONFIRMED", "2026-12-04", "2026-12-05");
        proposal(reservationId, "ROOM_ASSIGN", "PROPOSED", "2026-12-04");
        proposal(data.reservation(guestId, "CONFIRMED", "2026-12-04", "2026-12-05"), "ROOM_ASSIGN", "PROPOSED",
                "2026-12-04");
        proposal(data.reservation(guestId, "CONFIRMED", "2026-12-04", "2026-12-05"), "ROOM_ASSIGN", "EXPIRED",
                "2026-12-04");
        proposal(data.reservation(guestId, "CONFIRMED", "2026-12-05", "2026-12-06"), "ROOM_ASSIGN", "PROPOSED",
                "2026-12-05");

        summary().andExpect(jsonPath("$.data.pendingRoomAssignProposals").value(before + 2));
    }

    @Test
    @DisplayName("요약: 하우스키핑 권한은 403")
    void summary_housekeeping_forbidden() throws Exception {
        mockMvc.perform(get("/api/front-desk/summary").session(data.login("summary-hk", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden());
    }

    private long reservation(String status, String checkIn, String checkOut, long roomTypeId) {
        long reservationId = data.reservation(guestId, status, checkIn, checkOut);
        frontDesk.add(FrontDeskTestData.view(reservationId, guestId, "SATO KEN", status, roomTypeId, roomTypeId,
                checkIn, checkOut, 0));
        return reservationId;
    }

    private long stayingReservation(String status, String checkIn, String checkOut, long roomTypeId) {
        long reservationId = data.reservation(guestId, status, checkIn, checkOut);
        staying.add(FrontDeskTestData.view(reservationId, guestId, "SATO KEN", status, roomTypeId, roomTypeId,
                checkIn, checkOut, 0));
        return reservationId;
    }

    private void proposal(long reservationId, String kind, String status, String targetDate) {
        jdbcTemplate.update("""
                INSERT INTO ai_proposal (kind, source_feature, batch_id, target_type, target_id, target_business_date,
                                         payload, status, created_at)
                VALUES (?, 'AI-1', gen_random_uuid(), 'RESERVATION', ?, ?::date, '{}'::jsonb, ?, now())
                """, kind, reservationId, targetDate, status);
    }

    private ResultActions summary() throws Exception {
        return mockMvc.perform(get("/api/front-desk/summary").session(admin));
    }
}
