package com.ssafy.hotelpms.operations.frontdesk;

import static com.ssafy.hotelpms.operations.frontdesk.FrontDeskTestData.STD;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.reservation.NightRateContract.NightRate;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalDate;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// OP-03 오늘 출발, OP-04 투숙 중. 영업일 12/4, 체크아웃 시각 11:00
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FrontDeskStayListApiTest {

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
    long guestId;
    List<ReservationView> frontDesk;

    @BeforeEach
    void setUp() {
        data = new FrontDeskTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("stay-list-admin", Role.ADMIN);
        adminId = data.user("stay-list-admin", Role.ADMIN);
        guestId = data.guest("한지우", null);
        frontDesk = new ArrayList<>();
        doAnswer(invocation -> List.copyOf(frontDesk)).when(salesContract).findFrontDesk(DEC_04);
        doReturn(Map.of()).when(salesContract).findNightRates(anyCollection());
    }

    @Test
    @DisplayName("출발·투숙 중: 대상이 없으면 빈 배열")
    void lists_none_emptyArray() throws Exception {
        departures().andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(0)));
        inHouse().andExpect(status().isOk()).andExpect(jsonPath("$.data", hasSize(0)));
    }

    @Test
    @DisplayName("출발: 체크아웃일 = 영업일인 IN_HOUSE·CHECKED_OUT만. 마지막 유효 배정 호실, 박 수, 원장 잔액, 퇴실 지연")
    void departures_fields() throws Exception {
        long departingId = reservation("IN_HOUSE", "2026-12-01", "2026-12-04");
        data.assignment(departingId, data.room("7101", STD, "DIRTY"), "2026-12-01", "2026-12-03");
        data.assignment(departingId, data.room("7201", STD, "DIRTY"), "2026-12-03", "2026-12-04");
        long folioId = data.folio(departingId, null);
        data.item(folioId, "PAYMENT", "PREPAID", -300000, "CARD", null, "2026-11-20", adminId);
        data.item(folioId, "ROOM_CHARGE", "ROOM", 210000, null, "2026-12-01", "2026-12-01", adminId);
        data.item(folioId, "ROOM_CHARGE", "ROOM", 102000, null, "2026-12-02", "2026-12-02", adminId);
        data.stay(departingId, adminId, "2026-12-01T15:00:00+09:00", null);
        reservation("IN_HOUSE", "2026-12-03", "2026-12-06");
        reservation("CONFIRMED", "2026-12-04", "2026-12-05");

        departures().andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].reservationId").value(departingId))
                .andExpect(jsonPath("$.data[0].status").value("IN_HOUSE"))
                .andExpect(jsonPath("$.data[0].source").value("FRONT"))
                .andExpect(jsonPath("$.data[0].guestId").value(guestId))
                .andExpect(jsonPath("$.data[0].guestName").value("한지우"))
                .andExpect(jsonPath("$.data[0].guestPhone").value(not(data.phone(guestId))))
                .andExpect(jsonPath("$.data[0].roomNo").value("7201"))
                .andExpect(jsonPath("$.data[0].roomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data[0].checkInDate").value("2026-12-01"))
                .andExpect(jsonPath("$.data[0].checkOutDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data[0].nights").value(3))
                .andExpect(jsonPath("$.data[0].folioId").value(folioId))
                .andExpect(jsonPath("$.data[0].balance").value(12000))
                // 영업일 12/4 11:00이 이미 지난 시각이라 지연 분이 있음
                .andExpect(jsonPath("$.data[0].lateMinutes").value(greaterThan(0)))
                .andExpect(jsonPath("$.data[0].checkedOutAt").value(nullValue()));
    }

    @Test
    @DisplayName("출발: IN_HOUSE는 호실 번호 순(층 → 번호), 이어서 CHECKED_OUT은 체크아웃 시각 순, 퇴실 지연 0")
    void departures_order() throws Exception {
        long upper = departing("IN_HOUSE", "7201");
        long lower = departing("IN_HOUSE", "7102");
        long lowest = departing("IN_HOUSE", "7010");
        long lateOut = departing("CHECKED_OUT", "7001");
        data.stay(lateOut, adminId, "2026-12-02T15:00:00+09:00", "2026-12-04T10:40:00+09:00");
        long earlyOut = departing("CHECKED_OUT", "7002");
        data.stay(earlyOut, adminId, "2026-12-02T15:00:00+09:00", "2026-12-04T09:10:00+09:00");

        departures().andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].reservationId", contains((int) lowest, (int) lower, (int) upper,
                        (int) earlyOut, (int) lateOut)))
                .andExpect(jsonPath("$.data[3].checkedOutAt").value("2026-12-04T09:10:00+09:00"))
                .andExpect(jsonPath("$.data[3].lateMinutes").value(0))
                .andExpect(jsonPath("$.data[3].folioId").value(nullValue()))
                .andExpect(jsonPath("$.data[3].balance").value(0));
    }

    @Test
    @DisplayName("투숙 중: 영업일 밤 호실, 남은 박, 원장 잔액, 받을 금액(미전기 객실료, 계약 ⑤ 묶음 조회 한 번), OC·OD")
    void inHouse_fields() throws Exception {
        long reservationId = reservation("IN_HOUSE", "2026-12-02", "2026-12-06");
        data.assignment(reservationId, data.room("7101", STD, "CLEAN"), "2026-12-02", "2026-12-04");
        long roomId = data.room("7201", STD, "CLEANING");
        data.assignment(reservationId, roomId, "2026-12-04", "2026-12-06");
        long folioId = data.folio(reservationId, null);
        data.item(folioId, "PAYMENT", "PREPAID", -400000, "CARD", null, "2026-11-20", adminId);
        data.item(folioId, "ROOM_CHARGE", "ROOM", 100000, null, "2026-12-02", "2026-12-02", adminId);
        data.item(folioId, "ROOM_CHARGE", "ROOM", 100000, null, "2026-12-03", "2026-12-03", adminId);
        doReturn(Map.of(reservationId, List.of(night("2026-12-02"), night("2026-12-03"), night("2026-12-04"),
                night("2026-12-05")))).when(salesContract).findNightRates(anyCollection());
        reservation("CONFIRMED", "2026-12-04", "2026-12-05");
        reservation("CHECKED_OUT", "2026-12-01", "2026-12-04");

        inHouse().andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].reservationId").value(reservationId))
                .andExpect(jsonPath("$.data[0].reservationNo").value("R-FRT-" + reservationId))
                .andExpect(jsonPath("$.data[0].source").value("FRONT"))
                .andExpect(jsonPath("$.data[0].guestName").value("한지우"))
                .andExpect(jsonPath("$.data[0].roomId").value(roomId))
                .andExpect(jsonPath("$.data[0].roomNo").value("7201"))
                .andExpect(jsonPath("$.data[0].roomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data[0].nightsLeft").value(2))
                .andExpect(jsonPath("$.data[0].folioId").value(folioId))
                .andExpect(jsonPath("$.data[0].balance").value(-200000))
                .andExpect(jsonPath("$.data[0].amountDue").value(0))
                .andExpect(jsonPath("$.data[0].hkStatus").value("CLEANING"))
                .andExpect(jsonPath("$.data[0].roomStatusCode").value("OD"));
        // 미전기 객실료는 묶음 조회 한 번, 예약별 조회는 부르지 않음
        verify(salesContract, times(1)).findNightRates(anyCollection());
        verify(salesContract, never()).findNightRates(anyLong());

        // 미전기 2박(12/4·12/5, 박당 150,000) + 원장 −200,000 = 받을 금액 100,000
        doReturn(Map.of(reservationId, List.of(night("2026-12-02"), night("2026-12-03"),
                nightOf("2026-12-04", 150000), nightOf("2026-12-05", 150000))))
                .when(salesContract).findNightRates(anyCollection());
        inHouse().andExpect(jsonPath("$.data[0].amountDue").value(100000));
    }

    @Test
    @DisplayName("투숙 중: 오늘 퇴실하는 예약은 마지막 밤 호실, 남은 박 0. 호실 번호 순")
    void inHouse_departingTodayAndOrder() throws Exception {
        long departingId = reservation("IN_HOUSE", "2026-12-02", "2026-12-04");
        data.assignment(departingId, data.room("7301", STD, "INSPECTED"), "2026-12-02", "2026-12-04");
        long stayingId = reservation("IN_HOUSE", "2026-12-03", "2026-12-05");
        data.assignment(stayingId, data.room("7105", STD, "DIRTY"), "2026-12-03", "2026-12-05");

        inHouse().andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].reservationId", contains((int) stayingId, (int) departingId)))
                .andExpect(jsonPath("$.data[1].roomNo").value("7301"))
                .andExpect(jsonPath("$.data[1].nightsLeft").value(0))
                .andExpect(jsonPath("$.data[1].roomStatusCode").value("OC"))
                .andExpect(jsonPath("$.data[1].folioId").value(nullValue()));
    }

    @Test
    @DisplayName("출발·투숙 중: 하우스키핑 권한은 403")
    void lists_housekeeping_forbidden() throws Exception {
        MockHttpSession housekeeper = data.login("stay-list-hk", Role.HOUSEKEEPING);
        mockMvc.perform(get("/api/front-desk/departures").session(housekeeper)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/front-desk/in-house").session(housekeeper)).andExpect(status().isForbidden());
    }

    private long departing(String status, String roomNo) {
        long reservationId = reservation(status, "2026-12-02", "2026-12-04");
        data.assignment(reservationId, data.room(roomNo, STD, "DIRTY"), "2026-12-02", "2026-12-04");
        return reservationId;
    }

    private long reservation(String status, String checkIn, String checkOut) {
        long reservationId = data.reservation(guestId, status, checkIn, checkOut);
        frontDesk.add(FrontDeskTestData.view(reservationId, guestId, "한지우", status, STD, STD, checkIn, checkOut,
                0));
        return reservationId;
    }

    private static NightRate night(String stayDate) {
        return nightOf(stayDate, 100000);
    }

    private static NightRate nightOf(String stayDate, long amount) {
        return new NightRate(LocalDate.parse(stayDate), amount);
    }

    private ResultActions departures() throws Exception {
        return mockMvc.perform(get("/api/front-desk/departures").session(admin));
    }

    private ResultActions inHouse() throws Exception {
        return mockMvc.perform(get("/api/front-desk/in-house").session(admin));
    }
}
