package com.ssafy.hotelpms.operations.frontdesk;

import static com.ssafy.hotelpms.operations.frontdesk.FrontDeskTestData.DLX;
import static com.ssafy.hotelpms.operations.frontdesk.FrontDeskTestData.STD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.reservation.NightRateContract.NightRate;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.sql.DataSource;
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
class ReservationStayApiTest {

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
    Map<Long, List<NightRate>> nightRates;

    @BeforeEach
    void setUp() {
        data = new FrontDeskTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("stay-admin", Role.ADMIN);
        adminId = data.user("stay-admin", Role.ADMIN);
        views = new HashMap<>();
        nightRates = new HashMap<>();
        doAnswer(invocation -> ((Collection<?>) invocation.getArgument(0)).stream()
                .map(views::get)
                .filter(Objects::nonNull)
                .toList())
                .when(salesContract).findReservations(anyCollection());
        doAnswer(invocation -> nightRates.getOrDefault((Long) invocation.getArgument(0), List.of()))
                .when(salesContract).findNightRates(anyLong());
    }

    @Test
    @DisplayName("투숙 중: 영업일 밤 호실, 배정 이력(해제 포함), 투숙 기록, 폴리오 요약, 퇴실 지연")
    void findStay_inHouse_returnsAll() throws Exception {
        long guestId = data.guest("오세린", "OH SERIN");
        long id = data.reservation(guestId, "IN_HOUSE", "2026-12-02", "2026-12-05");
        views.put(id, FrontDeskTestData.view(id, guestId, "다른 이름", "IN_HOUSE", DLX, DLX,
                "2026-12-02", "2026-12-05", 6));
        long oldRoom = data.room("7902", DLX, "INSPECTED");
        long room = data.room("7901", DLX, "DIRTY");
        long released = data.assignment(id, oldRoom, "2026-12-02", "2026-12-05", adminId,
                "2026-11-30T10:00:00+09:00", true);
        long current = data.assignment(id, room, "2026-12-02", "2026-12-05", adminId,
                "2026-12-01T17:10:00+09:00", false);
        data.stay(id, adminId, "2026-12-02T15:50:00+09:00", null);
        long housekeeper = data.user("stay-hk", Role.HOUSEKEEPING);
        data.task(room, "STAYOVER", "2026-12-03", "DONE", housekeeper, "2026-12-03T11:05:00+09:00");
        long folioId = data.folio(id, 200000L);
        data.item(folioId, "PAYMENT", "PREPAID", -630000, "CARD", null, "2026-11-20", adminId);
        data.item(folioId, "ROOM_CHARGE", "ROOM", 210000, null, "2026-12-02", "2026-12-02", adminId);
        data.item(folioId, "ROOM_CHARGE", "ROOM", 210000, null, "2026-12-03", "2026-12-03", adminId);
        data.item(folioId, "INCIDENTAL", "MINIBAR", 18000, null, null, "2026-12-03", adminId);
        nightRates.put(id, List.of(night("2026-12-02"), night("2026-12-03"), night("2026-12-04")));
        String phone = data.phone(guestId);

        stay(id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.businessDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.reservation.status").value("IN_HOUSE"))
                .andExpect(jsonPath("$.data.reservation.version").value(6))
                .andExpect(jsonPath("$.data.reservation.guestName").value("오세린"))
                .andExpect(jsonPath("$.data.reservation.guestNameEn").value("OH SERIN"))
                .andExpect(jsonPath("$.data.reservation.nameCheckNeeded").value(false))
                .andExpect(jsonPath("$.data.reservation.guestPhone")
                        .value("010-****-" + phone.substring(phone.length() - 4)))
                .andExpect(jsonPath("$.data.reservation.roomTypeCode").value("DLX"))
                .andExpect(jsonPath("$.data.reservation.roomTypeName").value("디럭스"))
                .andExpect(jsonPath("$.data.reservation.upgraded").value(false))
                .andExpect(jsonPath("$.data.reservation.nights").value(3))
                .andExpect(jsonPath("$.data.reservation.eta").value("16:00"))
                .andExpect(jsonPath("$.data.reservation.arrivalAt").value("2026-12-02T16:00:00+09:00"))
                .andExpect(jsonPath("$.data.room.roomNo").value("7901"))
                .andExpect(jsonPath("$.data.room.roomTypeCode").value("DLX"))
                .andExpect(jsonPath("$.data.room.hkStatus").value("DIRTY"))
                .andExpect(jsonPath("$.data.room.ready").value(false))
                .andExpect(jsonPath("$.data.room.lastCleanedAt").value("2026-12-03T11:05:00+09:00"))
                .andExpect(jsonPath("$.data.room.lastCleanedBy").value("stay-hk"))
                .andExpect(jsonPath("$.data.room.housekeeping").value(nullValue()))
                .andExpect(jsonPath("$.data.fullyAssigned").value(true))
                .andExpect(jsonPath("$.data.assignments.length()").value(2))
                .andExpect(jsonPath("$.data.assignments[0].assignmentId").value(released))
                .andExpect(jsonPath("$.data.assignments[0].releasedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.assignments[1].assignmentId").value(current))
                .andExpect(jsonPath("$.data.assignments[1].roomNo").value("7901"))
                .andExpect(jsonPath("$.data.assignments[1].assignedByName").value("stay-admin"))
                .andExpect(jsonPath("$.data.stay.idCheckedByName").value("stay-admin"))
                .andExpect(jsonPath("$.data.stay.checkedInAt").value("2026-12-02T15:50:00+09:00"))
                .andExpect(jsonPath("$.data.stay.earlyCheckIn").value(false))
                .andExpect(jsonPath("$.data.stay.penaltyWaived").value(nullValue()))
                .andExpect(jsonPath("$.data.folio.folioId").value(folioId))
                .andExpect(jsonPath("$.data.folio.status").value("OPEN"))
                .andExpect(jsonPath("$.data.folio.balance").value(-192000))
                .andExpect(jsonPath("$.data.folio.amountDue").value(18000))
                .andExpect(jsonPath("$.data.folio.prepaidAmount").value(630000))
                .andExpect(jsonPath("$.data.folio.prepaidMethod").value("CARD"))
                .andExpect(jsonPath("$.data.folio.preauthAmount").value(200000))
                .andExpect(jsonPath("$.data.folio.preauthUsed").value(18000))
                .andExpect(jsonPath("$.data.earlyCheckInNow").value(false))
                .andExpect(jsonPath("$.data.lateCheckOutMinutes").value(greaterThan(0)))
                .andExpect(jsonPath("$.data.nightAuditRunning").value(false));
    }

    @Test
    @DisplayName("도착 전: 이름 확인 필요, 일부만 배정이면 fullyAssigned false, 이전 손님 퇴실 지연이면 준비 안 됨")
    void findStay_confirmed_showsCheckInConditions() throws Exception {
        long guestId = data.guest("김민수", null);
        long id = data.reservation(guestId, "CONFIRMED", "2026-12-04", "2026-12-06");
        views.put(id, FrontDeskTestData.view(id, guestId, "김민지", "CONFIRMED", STD, STD,
                "2026-12-04", "2026-12-06", 3));
        long room = data.room("7101", STD, "CLEAN");
        data.assignment(id, room, "2026-12-04", "2026-12-05");
        long previousGuest = data.guest("이전손님", null);
        long previous = data.reservation(previousGuest, "IN_HOUSE", "2026-12-02", "2026-12-04");
        data.assignment(previous, room, "2026-12-02", "2026-12-04");
        data.stay(previous, adminId, "2026-12-02T15:00:00+09:00", null);
        long housekeeper = data.user("stay-hk", Role.HOUSEKEEPING);
        long taskId = data.task(room, "CHECKOUT", "2026-12-04", "ASSIGNED", housekeeper, null);

        stay(id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reservation.nameCheckNeeded").value(true))
                .andExpect(jsonPath("$.data.reservation.bookedGuestName").value("김민지"))
                .andExpect(jsonPath("$.data.room.roomNo").value("7101"))
                .andExpect(jsonPath("$.data.room.hkStatus").value("CLEAN"))
                .andExpect(jsonPath("$.data.room.previousGuestStaying").value(true))
                .andExpect(jsonPath("$.data.room.ready").value(false))
                .andExpect(jsonPath("$.data.room.housekeeping.taskId").value(taskId))
                .andExpect(jsonPath("$.data.room.housekeeping.queuePosition").value(1))
                .andExpect(jsonPath("$.data.fullyAssigned").value(false))
                .andExpect(jsonPath("$.data.stay").value(nullValue()))
                .andExpect(jsonPath("$.data.folio").value(nullValue()))
                .andExpect(jsonPath("$.data.earlyCheckInNow").value(false))
                .andExpect(jsonPath("$.data.lateCheckOutMinutes").value(0));

        jdbcTemplate.update("UPDATE stay SET checked_out_at = now() WHERE reservation_id = ?", previous);
        stay(id)
                .andExpect(jsonPath("$.data.room.previousGuestStaying").value(false))
                .andExpect(jsonPath("$.data.room.ready").value(true));
    }

    @Test
    @DisplayName("체크인 시각 전 도착 예약은 얼리 체크인 칸, 체크아웃 시각 전 투숙은 퇴실 지연 0")
    void findStay_futureDates_earlyAndNotLate() throws Exception {
        long guestId = data.guest("미래", null);
        long id = data.reservation(guestId, "CONFIRMED", "2099-01-01", "2099-01-02");
        views.put(id, FrontDeskTestData.view(id, guestId, "미래", "CONFIRMED", STD, STD,
                "2099-01-01", "2099-01-02", 0));

        stay(id)
                .andExpect(jsonPath("$.data.earlyCheckInNow").value(true))
                .andExpect(jsonPath("$.data.room").value(nullValue()))
                .andExpect(jsonPath("$.data.fullyAssigned").value(false));

        views.put(id, FrontDeskTestData.view(id, guestId, "미래", "IN_HOUSE", STD, STD,
                "2098-12-31", "2099-01-02", 0));
        stay(id)
                .andExpect(jsonPath("$.data.earlyCheckInNow").value(false))
                .andExpect(jsonPath("$.data.lateCheckOutMinutes").value(0));
    }

    @Test
    @DisplayName("체크아웃 뒤: 마지막 배정 호실, 이어진 두 배정은 기간 전체를 덮음")
    void findStay_checkedOut_returnsLastRoom() throws Exception {
        long guestId = data.guest("한지우", null);
        long id = data.reservation(guestId, "CHECKED_OUT", "2026-12-01", "2026-12-04");
        views.put(id, FrontDeskTestData.view(id, guestId, "한지우", "CHECKED_OUT", STD, STD,
                "2026-12-01", "2026-12-04", 5));
        data.assignment(id, data.room("7201", STD, "DIRTY"), "2026-12-01", "2026-12-03");
        data.assignment(id, data.room("7202", STD, "DIRTY"), "2026-12-03", "2026-12-04");

        stay(id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.room.roomNo").value("7202"))
                .andExpect(jsonPath("$.data.fullyAssigned").value(true))
                .andExpect(jsonPath("$.data.lateCheckOutMinutes").value(0));
    }

    @Test
    @DisplayName("일 마감 실행 기록이 잠겨 있으면 nightAuditRunning true")
    void findStay_nightAuditLocked_reportsRunning() throws Exception {
        long guestId = data.guest("마감", null);
        long id = data.reservation(guestId, "CONFIRMED", "2026-12-04", "2026-12-05");
        views.put(id, FrontDeskTestData.view(id, guestId, "마감", "CONFIRMED", STD, STD,
                "2026-12-04", "2026-12-05", 0));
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

            stay(id).andExpect(jsonPath("$.data.nightAuditRunning").value(true));

            auditConnection.rollback();
        } finally {
            jdbcTemplate.update("DELETE FROM night_audit_run WHERE business_date = DATE '2026-12-04'");
        }
    }

    @Test
    @DisplayName("예약이 없으면 404, 하우스키핑은 403")
    void findStay_invalid_rejects() throws Exception {
        stay(Long.MAX_VALUE)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
        mockMvc.perform(get("/api/reservations/{id}/stay", 1L)
                        .session(data.login("stay-hk-user", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden());
    }

    private ResultActions stay(long id) throws Exception {
        return mockMvc.perform(get("/api/reservations/{id}/stay", id).session(admin));
    }

    private static NightRate night(String date) {
        return new NightRate(LocalDate.parse(date), 210000);
    }
}
