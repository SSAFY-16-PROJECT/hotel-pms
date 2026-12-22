package com.ssafy.hotelpms.operations.nightaudit;

import static com.ssafy.hotelpms.operations.nightaudit.NightAuditTestData.NIGHT_AMOUNT;
import static com.ssafy.hotelpms.operations.nightaudit.NightAuditTestData.STD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = NightAuditTestData.DATABASE)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class NightAuditRunApiTest {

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
    @DisplayName("마감: 노쇼, 객실료, 연박 정비, 제안 만료를 한 번에 처리하고 영업일을 하루 넘김")
    void run_success() throws Exception {
        long noShow = data.arrival("이서준", "2026-12-06");
        data.folioItem(noShow, "PAYMENT", "PREPAID", -2 * NIGHT_AMOUNT, "CARD", null);
        long staying = data.inHouse("연박", data.room("7101", STD), "2026-12-03", "2026-12-06");
        data.proposal("2026-12-04", "PROPOSED");
        data.syncInventory("2026-12-04", "2026-12-08");
        int audits = businessDateAudits();

        run("2026-12-04", noShow).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DONE"))
                .andExpect(jsonPath("$.data.triggerType").value("MANUAL"))
                .andExpect(jsonPath("$.data.runByName").value("na-admin"))
                .andExpect(jsonPath("$.data.attemptCount").value(1))
                .andExpect(jsonPath("$.data.newBusinessDate").value("2026-12-05"))
                .andExpect(jsonPath("$.data.canRetry").value(false))
                .andExpect(jsonPath("$.data.result.noShows[0].reservationId").value(noShow))
                .andExpect(jsonPath("$.data.result.noShows[0].penaltyAmount").value(NIGHT_AMOUNT))
                .andExpect(jsonPath("$.data.result.reconcileWarnings", hasSize(0)))
                .andExpect(jsonPath("$.data.result.failure").value(nullValue()));

        assertThat(businessDate()).isEqualTo("2026-12-05");
        assertThat(roomCharges(staying)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT hk_status FROM room", String.class)).isEqualTo("DIRTY");
        assertThat(jdbcTemplate.queryForObject("SELECT business_date::text FROM housekeeping_task", String.class))
                .isEqualTo("2026-12-05");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM ai_proposal", String.class)).isEqualTo("EXPIRED");
        assertThat(businessDateAudits()).isEqualTo(audits + 1);
    }

    @Test
    @DisplayName("마감: 365일 뒤까지 재고와 요금을 열고, 요금은 같은 요일 금액을 복사, 고장 호실은 뺌. 마감한 날과 새 날짜를 OTA 전송 대상으로 적음")
    void run_opensNextDay() throws Exception {
        data.room("7101", STD);
        data.outOfOrder(data.room("7102", STD), "2027-12-01", "2027-12-10");
        data.syncInventory("2026-12-04", "2027-12-03");
        jdbcTemplate.update("""
                INSERT INTO daily_rate (room_type_id, rate_plan_id, stay_date, amount)
                SELECT 1, p.id, day::date, CASE WHEN day::date = '2027-11-27' THEN 170000 ELSE 120000 END
                FROM rate_plan p, generate_series('2026-12-04'::date, '2027-12-03'::date, interval '1 day') day
                WHERE p.code = 'NA_TEST'
                """);

        run("2026-12-04").andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForList("""
                SELECT stay_date || ' ' || room_count || ' ' || out_of_order_count || ' ' || sold_count || ' '
                       || stop_sell || ' ' || min_stay
                FROM inventory WHERE room_type_id = 1 AND stay_date > '2027-12-03'
                """, String.class)).containsExactly("2027-12-04 2 1 0 false 1");
        assertThat(jdbcTemplate.queryForList("""
                SELECT stay_date || ' ' || amount FROM daily_rate WHERE room_type_id = 1 AND stay_date > '2027-12-03'
                """, String.class)).containsExactly("2027-12-04 170000");
        assertThat(jdbcTemplate.queryForList(
                "SELECT merge_key FROM outbox_message WHERE merge_key LIKE 'ARI:1:%' ORDER BY merge_key",
                String.class)).containsExactly("ARI:1:2026-12-04", "ARI:1:2027-12-04");
    }

    @Test
    @DisplayName("마감: 빠진 날이 여러 날이면 모두 열고, 요금은 마지막으로 연 한 주를 되풀이")
    void run_opensMissedDays() throws Exception {
        data.syncInventory("2026-12-04", "2027-11-24");
        jdbcTemplate.update("""
                INSERT INTO daily_rate (room_type_id, rate_plan_id, stay_date, amount)
                SELECT 1, p.id, day::date, 100000 + 1000 * extract(isodow FROM day)::int
                FROM rate_plan p, generate_series('2026-12-04'::date, '2027-11-24'::date, interval '1 day') day
                WHERE p.code = 'NA_TEST'
                """);

        run("2026-12-04").andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM inventory WHERE room_type_id = 1 AND stay_date > '2027-11-24'", Integer.class))
                .isEqualTo(10);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM daily_rate WHERE room_type_id = 1 AND stay_date > '2027-11-24'
                  AND amount = 100000 + 1000 * extract(isodow FROM stay_date)::int
                """, Integer.class)).isEqualTo(10);
    }

    @Test
    @DisplayName("마감: 대조가 어긋나도 경고만 남기고 끝남")
    void run_reconcileWarning() throws Exception {
        data.room("7101", STD);
        data.syncInventory("2026-12-04", "2026-12-05");
        jdbcTemplate.update("UPDATE inventory SET sold_count = 1 WHERE room_type_id = 1 AND stay_date = '2026-12-05'");

        run("2026-12-04").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DONE"))
                .andExpect(jsonPath("$.data.result.reconcileWarnings", hasSize(1)))
                .andExpect(jsonPath("$.data.result.reconcileWarnings[0].kind").value("SOLD_COUNT"))
                .andExpect(jsonPath("$.data.result.reconcileWarnings[0].stayDate").value("2026-12-05"));
    }

    @Test
    @DisplayName("마감: 노쇼로 풀린 오버부킹은 해소, 남은 건은 결과에 보여 주고 만료. 다른 날짜는 그대로 둠")
    void run_expiresOverbookings() throws Exception {
        data.inHouse("투숙", data.room("7101", STD), "2026-12-03", "2026-12-06");
        long noShow = data.arrival("노쇼", "2026-12-05");
        data.syncInventory("2026-12-04", "2026-12-05");
        jdbcTemplate.update("UPDATE inventory SET sold_count = 1 WHERE room_type_id = 3");
        jdbcTemplate.update("""
                INSERT INTO overbooking_case (room_type_id, stay_date, over_count, over_limit, status, created_at)
                VALUES (1, '2026-12-04', 1, true, 'OPEN', now()), (3, '2026-12-04', 1, true, 'OPEN', now()),
                       (3, '2026-12-05', 1, true, 'OPEN', now())
                """);
        mockMvc.perform(get("/api/night-audit/status").session(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.plan.overbookingExpireCount").value(2));

        run("2026-12-04", noShow).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result.expiredOverbookings", hasSize(1)))
                .andExpect(jsonPath("$.data.result.expiredOverbookings[0].roomTypeCode").value("DLX"))
                .andExpect(jsonPath("$.data.result.expiredOverbookings[0].overCount").value(1));

        assertThat(jdbcTemplate.queryForList("""
                SELECT room_type_id || ' ' || stay_date || ' ' || status FROM overbooking_case
                ORDER BY stay_date, room_type_id
                """, String.class))
                .containsExactly("1 2026-12-04 RESOLVED", "3 2026-12-04 EXPIRED", "3 2026-12-05 OPEN");
    }

    @Test
    @DisplayName("O066: 남은 출발이 있거나 노쇼 확인 목록이 지금 도착과 다르면 실행 기록 없이 거부")
    void run_precheckChanged() throws Exception {
        long arrival = data.arrival("박도착", "2026-12-05");
        run("2026-12-04").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O066"))
                .andExpect(jsonPath("$.data.arrivals[0].reservationId").value(arrival));

        data.inHouse("윤태호", data.room("7101", STD), "2026-12-02", "2026-12-04");
        run("2026-12-04", arrival).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.data.departures", hasSize(1)))
                .andExpect(jsonPath("$.data.cleanings", hasSize(0)));

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM night_audit_run", Integer.class)).isZero();
        assertThat(businessDate()).isEqualTo("2026-12-04");
    }

    @Test
    @DisplayName("O066: 진행 중인 청소가 있으면 거부. 끝나면 마감하고 시작 전 퇴실 정비는 새 영업일로")
    void run_cleaningInProgress() throws Exception {
        long taskId = data.housekeepingTask(data.room("7101", STD), "CHECKOUT", "IN_PROGRESS");
        long waitingRoom = data.room("7102", STD);
        jdbcTemplate.update("UPDATE room SET hk_status = 'DIRTY' WHERE id = ?", waitingRoom);
        data.housekeepingTask(waitingRoom, "CHECKOUT", "UNASSIGNED");

        run("2026-12-04").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O066"))
                .andExpect(jsonPath("$.data.cleanings[0].roomNo").value("7101"));
        assertThat(businessDate()).isEqualTo("2026-12-04");

        jdbcTemplate.update("UPDATE housekeeping_task SET status = 'DONE', done_at = now() WHERE id = ?", taskId);
        run("2026-12-04").andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForList("SELECT room_id FROM housekeeping_task WHERE business_date = '2026-12-05'",
                Long.class)).containsExactly(waitingRoom);
    }

    @Test
    @DisplayName("O064: 이미 마감했거나 현재 영업일이 아님")
    void run_alreadyDone() throws Exception {
        run("2026-12-04").andExpect(status().isOk());

        run("2026-12-04").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("O064"));
        run("2026-12-07").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("O064"));
        assertThat(businessDate()).isEqualTo("2026-12-05");
    }

    @Test
    @DisplayName("이른 마감: 영업일이 오늘이거나 오늘보다 앞서도 마감")
    void run_early() throws Exception {
        LocalDate today = StayTimes.now().toLocalDate();
        data.businessDate(today);
        run(today.toString()).andExpect(status().isOk());

        run(today.plusDays(1).toString()).andExpect(status().isOk());
        assertThat(businessDate()).isEqualTo(today.plusDays(2).toString());
    }

    @Test
    @DisplayName("O066: 요금 없는 투숙이 있으면 예약을 알려 주며 실행 기록 없이 거부")
    void run_missingRate() throws Exception {
        long staying = data.inHouse("요금 없음", data.room("7101", STD), "2026-12-03", "2026-12-06");
        jdbcTemplate.update("DELETE FROM reservation_night WHERE reservation_id = ? AND stay_date = '2026-12-04'",
                staying);

        run("2026-12-04").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O066"))
                .andExpect(jsonPath("$.data.missingRates[0].reservationId").value(staying));
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM night_audit_run", Integer.class)).isZero();
    }

    @Test
    @DisplayName("O067: 중간에 실패하면 전부 되돌리고 사유를 남김. 고친 뒤 같은 기록으로 다시 실행")
    void run_failsAndRetries() throws Exception {
        long noShow = data.arrival("이서준", "2026-12-05");
        long staying = data.inHouse("폴리오 닫힘", data.room("7101", STD), "2026-12-03", "2026-12-06");
        jdbcTemplate.update("UPDATE folio SET status = 'CLOSED', closed_at = now() WHERE reservation_id = ?", staying);
        data.syncInventory("2026-12-04", "2026-12-08");

        String body = run("2026-12-04", noShow).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("O067"))
                .andReturn().getResponse().getContentAsString();

        int runId = JsonPath.read(body, "$.data.runId");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM reservation WHERE id = ?", String.class, noShow))
                .isEqualTo("CONFIRMED");
        assertThat(businessDate()).isEqualTo("2026-12-04");
        mockMvc.perform(get("/api/night-audit/status").session(admin))
                .andExpect(jsonPath("$.data.run.id").value(runId))
                .andExpect(jsonPath("$.data.run.status").value("FAILED"))
                .andExpect(jsonPath("$.data.run.lastError").value("열린 폴리오 없음"))
                .andExpect(jsonPath("$.data.canRun").value(true));

        jdbcTemplate.update("UPDATE folio SET status = 'OPEN', closed_at = NULL WHERE reservation_id = ?", staying);
        run("2026-12-04", noShow).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(runId))
                .andExpect(jsonPath("$.data.attemptCount").value(2))
                .andExpect(jsonPath("$.data.lastError").value("열린 폴리오 없음"));
        assertThat(roomCharges(staying)).isEqualTo(1);
    }

    @Test
    @DisplayName("동시 실행: 여러 번 눌러도 한 번만 마감")
    void run_concurrently() throws Exception {
        long staying = data.inHouse("연박", data.room("7101", STD), "2026-12-03", "2026-12-06");

        List<CompletableFuture<Integer>> requests = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            requests.add(CompletableFuture.supplyAsync(() -> statusOf(() -> run("2026-12-04"))));
        }

        assertThat(requests.stream().map(CompletableFuture::join).toList())
                .containsExactlyInAnyOrder(200, 409, 409, 409);
        assertThat(businessDate()).isEqualTo("2026-12-05");
        assertThat(roomCharges(staying)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM night_audit_run", String.class))
                .isEqualTo("DONE");
    }

    @Test
    @DisplayName("마감 중: 폴리오 입력과 체크아웃은 C006, 두 번째 실행은 O065. 끝나면 다시 됨")
    void run_blocksStaffInput() throws Exception {
        long roomId = data.room("7101", STD);
        long staying = data.inHouse("연박", roomId, "2026-12-03", "2026-12-06");
        long folioId = jdbcTemplate.queryForObject("SELECT id FROM folio WHERE reservation_id = ?", Long.class,
                staying);

        CompletableFuture<Integer> closing = transactionTemplate.execute(status -> {
            jdbcTemplate.queryForList("SELECT id FROM room WHERE id = ? FOR UPDATE", roomId);
            CompletableFuture<Integer> request = CompletableFuture.supplyAsync(
                    () -> statusOf(() -> run("2026-12-04")));
            CompletableFuture.runAsync(() -> {
                awaitRunning();
                assertBlocked("/api/folios/" + folioId + "/items",
                        "{ \"itemType\": \"INCIDENTAL\", \"code\": \"MINIBAR\", \"amount\": 1000 }");
                assertBlocked("/api/reservations/" + staying + "/check-out", "{ \"version\": 0 }");
                assertThat(statusOf(() -> run("2026-12-04"))).isEqualTo(409);
            }).join();
            return request;
        });

        assertThat(closing.get(10, TimeUnit.SECONDS)).isEqualTo(200);
        send("/api/folios/" + folioId + "/items",
                "{ \"itemType\": \"INCIDENTAL\", \"code\": \"MINIBAR\", \"amount\": 1000 }").andExpect(status().isOk());
    }

    @Test
    @DisplayName("입력 오류 C002, 하우스키핑 A002")
    void run_rejectsInput() throws Exception {
        send("/api/night-audit/run", "{ \"noShowReservationIds\": [] }").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"));
        mockMvc.perform(post("/api/night-audit/run").session(data.login("na-hk", Role.HOUSEKEEPING))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"businessDate\": \"2026-12-04\", \"noShowReservationIds\": [] }"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }

    private ResultActions run(String businessDate, Long... noShowReservationIds) throws Exception {
        return send("/api/night-audit/run", "{ \"businessDate\": \"%s\", \"noShowReservationIds\": %s }"
                .formatted(businessDate, List.of(noShowReservationIds)));
    }

    private ResultActions send(String url, String body) throws Exception {
        return mockMvc.perform(post(url).session(admin).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private void assertBlocked(String url, String body) {
        try {
            send(url, body).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("C006"));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void awaitRunning() {
        for (int i = 0; i < 100; i++) {
            Boolean waiting = jdbcTemplate.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                                   WHERE wait_event_type = 'Lock' AND query ILIKE '%from room %')
                    """, Boolean.class);
            if (Boolean.TRUE.equals(waiting)) {
                return;
            }
            jdbcTemplate.queryForList("SELECT pg_sleep(0.05)");
        }
        throw new AssertionError("마감이 호실 잠금까지 오지 않음");
    }

    private static int statusOf(Call call) {
        try {
            return call.perform().andReturn().getResponse().getStatus();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String businessDate() {
        return jdbcTemplate.queryForObject("SELECT current_business_date::text FROM hotel_setting", String.class);
    }

    private int businessDateAudits() {
        return jdbcTemplate.queryForObject("""
                SELECT count(*) FROM audit_log
                WHERE target_type = 'HOTEL_SETTING' AND after ->> 'currentBusinessDate' = '2026-12-05'
                """, Integer.class);
    }

    private int roomCharges(long reservationId) {
        return jdbcTemplate.queryForObject("""
                SELECT count(*) FROM folio_item i JOIN folio f ON f.id = i.folio_id
                WHERE f.reservation_id = ? AND i.item_type = 'ROOM_CHARGE'
                """, Integer.class, reservationId);
    }

    private interface Call {

        ResultActions perform() throws Exception;
    }
}
