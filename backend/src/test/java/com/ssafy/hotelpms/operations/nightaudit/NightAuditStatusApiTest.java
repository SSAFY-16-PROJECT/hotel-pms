package com.ssafy.hotelpms.operations.nightaudit;

import static com.ssafy.hotelpms.operations.nightaudit.NightAuditTestData.NIGHT_AMOUNT;
import static com.ssafy.hotelpms.operations.nightaudit.NightAuditTestData.STD;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import java.time.LocalDate;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = NightAuditTestData.DATABASE)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class NightAuditStatusApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    TransactionTemplate transactionTemplate;

    NightAuditTestData data;
    MockHttpSession admin;

    @BeforeEach
    void setUp() {
        data = new NightAuditTestData(jdbcTemplate);
        data.reset();
        admin = data.login("na-admin", Role.ADMIN);
    }

    @Test
    @DisplayName("점검: 할 일이 없으면 실행 가능, 실행 기록 null")
    void status_empty() throws Exception {
        data.room("7101", STD);

        find().andExpect(jsonPath("$.data.businessDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.nextBusinessDate").value("2026-12-05"))
                .andExpect(jsonPath("$.data.nightAuditTime").value("02:00"))
                .andExpect(jsonPath("$.data.businessDateBehind").value(true))
                .andExpect(jsonPath("$.data.closingEarly").value(false))
                .andExpect(jsonPath("$.data.running").value(false))
                .andExpect(jsonPath("$.data.run").value(nullValue()))
                .andExpect(jsonPath("$.data.departures", hasSize(0)))
                .andExpect(jsonPath("$.data.arrivals", hasSize(0)))
                .andExpect(jsonPath("$.data.plan.expectedOccupancy").value(0))
                .andExpect(jsonPath("$.data.canRun").value(true))
                .andExpect(jsonPath("$.data.blockReason").value(nullValue()));
    }

    @Test
    @DisplayName("점검: 체크아웃 안 한 출발이 있으면 실행 불가, 호실과 잔액 표시")
    void status_departuresRemain() throws Exception {
        long departure = data.inHouse("윤태호", data.room("7101", STD), "2026-12-02", "2026-12-04");
        data.folioItem(departure, "INCIDENTAL", "MINIBAR", 44000, null, null);
        data.inHouse("연박", data.room("7102", STD), "2026-12-03", "2026-12-06");

        find().andExpect(jsonPath("$.data.departures", hasSize(1)))
                .andExpect(jsonPath("$.data.departures[0].reservationId").value(departure))
                .andExpect(jsonPath("$.data.departures[0].guestName").value("윤태호"))
                .andExpect(jsonPath("$.data.departures[0].roomNo").value("7101"))
                .andExpect(jsonPath("$.data.departures[0].balance").value(44000))
                .andExpect(jsonPath("$.data.canRun").value(false))
                .andExpect(jsonPath("$.data.blockReason").value("DEPARTURES_REMAIN"));
    }

    @Test
    @DisplayName("점검: 영업일이 오늘이거나 오늘보다 앞서면 이른 마감으로 알리고 실행은 막지 않음")
    void status_early() throws Exception {
        LocalDate today = StayTimes.now().toLocalDate();
        data.businessDate(today);
        find().andExpect(jsonPath("$.data.closingEarly").value(true))
                .andExpect(jsonPath("$.data.canRun").value(true));

        data.businessDate(today.plusDays(1));
        find().andExpect(jsonPath("$.data.closingEarly").value(true))
                .andExpect(jsonPath("$.data.canRun").value(true));
    }

    @Test
    @DisplayName("점검: 진행 중인 청소가 있으면 실행 불가, 시작 전 청소는 막지 않음")
    void status_cleaningInProgress() throws Exception {
        data.housekeepingTask(data.room("7101", STD), "CHECKOUT", "ASSIGNED");
        find().andExpect(jsonPath("$.data.cleanings", hasSize(0)))
                .andExpect(jsonPath("$.data.canRun").value(true));

        data.housekeepingTask(data.room("7102", STD), "CHECKOUT", "IN_PROGRESS");
        find().andExpect(jsonPath("$.data.cleanings", hasSize(1)))
                .andExpect(jsonPath("$.data.cleanings[0].roomNo").value("7102"))
                .andExpect(jsonPath("$.data.cleanings[0].assigneeName").value("na-hk"))
                .andExpect(jsonPath("$.data.canRun").value(false))
                .andExpect(jsonPath("$.data.blockReason").value("CLEANING_IN_PROGRESS"));
    }

    @Test
    @DisplayName("점검: 체크인 안 한 오늘 도착만 나오고 실행은 막지 않음")
    void status_arrivals() throws Exception {
        long assigned = data.arrival("이서준", "2026-12-06");
        data.assign(assigned, data.room("7101", STD), "2026-12-04", "2026-12-06");
        data.folioItem(assigned, "PAYMENT", "PREPAID", -2 * NIGHT_AMOUNT, "CARD", null);
        long unassigned = data.arrival("박도착", "2026-12-05");
        jdbcTemplate.update("UPDATE reservation SET eta = '01:00' WHERE id = ?", unassigned);
        data.reservation("내일 도착", "CONFIRMED", "2026-12-05", "2026-12-06");

        find().andExpect(jsonPath("$.data.arrivals", hasSize(2)))
                .andExpect(jsonPath("$.data.arrivals[?(@.reservationId == %d)].roomNo", assigned).value("7101"))
                .andExpect(jsonPath("$.data.arrivals[?(@.reservationId == %d)].roomTypeCode", assigned).value("STD"))
                .andExpect(jsonPath("$.data.arrivals[?(@.reservationId == %d)].source", assigned).value("FRONT"))
                .andExpect(jsonPath("$.data.arrivals[?(@.reservationId == %d)].eta", assigned).value("20:00"))
                .andExpect(jsonPath("$.data.arrivals[?(@.reservationId == %d)].arrivalAt", assigned)
                        .value("2026-12-04T20:00:00+09:00"))
                .andExpect(jsonPath("$.data.arrivals[?(@.reservationId == %d)].arrivalAt", unassigned)
                        .value("2026-12-05T01:00:00+09:00"))
                .andExpect(jsonPath("$.data.arrivals[?(@.reservationId == %d)].roomNo", unassigned)
                        .value(contains(nullValue())))
                .andExpect(jsonPath("$.data.arrivals[?(@.reservationId == %d)].noShowPenalty", assigned)
                        .value((int) NIGHT_AMOUNT))
                .andExpect(jsonPath("$.data.arrivals[?(@.reservationId == %d)].noShowRefund", assigned)
                        .value((int) NIGHT_AMOUNT))
                .andExpect(jsonPath("$.data.arrivals[?(@.reservationId == %d)].noShowPenalty", unassigned).value(0))
                .andExpect(jsonPath("$.data.plan.noShowPenaltyTotal").value(NIGHT_AMOUNT))
                .andExpect(jsonPath("$.data.passed.unassignedArrivals").value(1))
                .andExpect(jsonPath("$.data.plan.noShowCount").value(2))
                .andExpect(jsonPath("$.data.canRun").value(true));
    }

    @Test
    @DisplayName("점검: 마감 때 하는 일. 요금 없는 박이 있으면 실행 불가. 새 영업일 퇴실은 연박 정비에서 빠지고, 예상 점유율은 고장 호실을 뺌")
    void status_plan() throws Exception {
        data.inHouse("연박", data.room("7101", STD), "2026-12-03", "2026-12-06");
        long noRate = data.inHouse("내일 퇴실", data.room("7102", STD), "2026-12-03", "2026-12-05");
        jdbcTemplate.update("DELETE FROM reservation_night WHERE reservation_id = ? AND stay_date = '2026-12-04'",
                noRate);
        data.outOfOrder(data.room("7103", STD), "2026-12-01", "2026-12-04");
        data.outOfOrder(data.room("7104", STD), "2026-12-05", "2026-12-06");
        data.room("7105", STD);
        data.proposal("2026-12-04", "PROPOSED");
        data.proposal("2026-12-04", "REJECTED");
        data.proposal("2026-12-05", "PROPOSED");

        find().andExpect(jsonPath("$.data.plan.roomChargeCount").value(2))
                .andExpect(jsonPath("$.data.plan.stayoverTaskCount").value(1))
                .andExpect(jsonPath("$.data.plan.proposalExpireCount").value(1))
                .andExpect(jsonPath("$.data.plan.expectedOccupancy").value(0.5))
                .andExpect(jsonPath("$.data.passed.missingRoomCharges").value(1))
                .andExpect(jsonPath("$.data.missingRates", hasSize(1)))
                .andExpect(jsonPath("$.data.missingRates[0].reservationId").value(noRate))
                .andExpect(jsonPath("$.data.missingRates[0].guestName").value("내일 퇴실"))
                .andExpect(jsonPath("$.data.missingRates[0].roomNo").value("7102"))
                .andExpect(jsonPath("$.data.canRun").value(false))
                .andExpect(jsonPath("$.data.blockReason").value("ROOM_RATE_MISSING"));
    }

    @Test
    @DisplayName("점검: 실패한 실행 기록은 사유와 함께 나오고 다시 실행 가능")
    void status_failedRun() throws Exception {
        data.run("2026-12-04", "FAILED", 2, "객실료 요금 없음");

        find().andExpect(jsonPath("$.data.run.status").value("FAILED"))
                .andExpect(jsonPath("$.data.run.attemptCount").value(2))
                .andExpect(jsonPath("$.data.run.lastError").value("객실료 요금 없음"))
                .andExpect(jsonPath("$.data.canRun").value(true));
    }

    @Test
    @DisplayName("점검: 잠기지 않은 RUNNING은 FAILED로, 잠긴 RUNNING은 실행 중으로")
    void status_running() throws Exception {
        data.run("2026-12-04", "RUNNING", 1, null);

        find().andExpect(jsonPath("$.data.running").value(false))
                .andExpect(jsonPath("$.data.run.status").value("FAILED"))
                .andExpect(jsonPath("$.data.canRun").value(true));

        transactionTemplate.execute(status -> {
            jdbcTemplate.queryForList("SELECT id FROM night_audit_run FOR UPDATE");
            return CompletableFuture.runAsync(() -> {
                try {
                    find().andExpect(jsonPath("$.data.running").value(true))
                            .andExpect(jsonPath("$.data.run.status").value("RUNNING"))
                            .andExpect(jsonPath("$.data.canRun").value(false))
                            .andExpect(jsonPath("$.data.blockReason").value("RUNNING"));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).join();
        });
    }

    @Test
    @DisplayName("점검: 이미 마감한 영업일은 실행 불가")
    void status_done() throws Exception {
        data.run("2026-12-04", "DONE", 1, null);

        find().andExpect(jsonPath("$.data.canRun").value(false))
                .andExpect(jsonPath("$.data.blockReason").value("ALREADY_DONE"));
    }

    @Test
    @DisplayName("권한: 하우스키핑은 403 A002")
    void status_forbidden() throws Exception {
        mockMvc.perform(get("/api/night-audit/status").session(data.login("na-hk", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }

    private ResultActions find() throws Exception {
        return mockMvc.perform(get("/api/night-audit/status").session(admin)).andExpect(status().isOk());
    }
}
