package com.ssafy.hotelpms.sales.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.hamcrest.Matchers;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ReservationManageApiTest {

    private static final String WINDOW = "from=2027-04-01&to=2027-04-10";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    JsonMapper jsonMapper;

    ReservationTestData data;
    MockHttpSession admin;

    @BeforeEach
    void setUp() {
        data = new ReservationTestData(jdbcTemplate, mockMvc, jsonMapper, "2027-04-01", "2027-04-10");
        admin = data.base.login("reservation-manage", Role.ADMIN);
        data.prepare(100_000);
        jdbcTemplate.update("""
                UPDATE reservation SET status = 'CANCELLED', cancelled_at = now(), cancel_reason = 'test'
                WHERE check_in_date BETWEEN DATE '2027-04-01' AND DATE '2027-04-10' AND status <> 'CANCELLED'
                """);
    }

    @AfterEach
    void tearDown() {
        data.clear();
    }

    @Test
    @DisplayName("예약 목록: 도착일 순, 도착일별 건수, 검색어, 상태, 머무는 날, 페이지")
    void search() throws Exception {
        String phone = ReservationTestData.nextPhone();
        long first = data.create(admin, "2027-04-01", "2027-04-03", phone);
        long second = data.create(admin, "2027-04-01", "2027-04-02", ReservationTestData.nextPhone());
        long third = data.create(admin, "2027-04-03", "2027-04-04", ReservationTestData.nextPhone());
        String firstNo = reservationNo(first);

        list(WINDOW + "&status=CONFIRMED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id").value(Matchers.contains((int) Math.min(first, second),
                        (int) Math.max(first, second), (int) third)))
                .andExpect(jsonPath("$.data.content[0].guestName").value("관리테스트"))
                .andExpect(jsonPath("$.data.content[0].roomTypeCode").value("STD"))
                .andExpect(jsonPath("$.data.content[0].roomNo").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.data.content[0].source").value("FRONT"))
                .andExpect(jsonPath("$.data.content[0].overbookingAffected").value(false))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.arrivalCounts[*].date")
                        .value(Matchers.contains("2027-04-01", "2027-04-03")))
                .andExpect(jsonPath("$.data.arrivalCounts[*].count").value(Matchers.contains(2, 1)));

        list("q=" + firstNo)
                .andExpect(jsonPath("$.data.content[*].id").value(Matchers.contains((int) first)))
                .andExpect(jsonPath("$.data.content[0].nights").value(2));
        list(WINDOW + "&status=CONFIRMED&q=" + phone.substring(phone.length() - 4))
                .andExpect(jsonPath("$.data.content[*].id").value(Matchers.contains((int) first)));
        list("date=2027-04-02&status=CONFIRMED")
                .andExpect(jsonPath("$.data.content[*].id").value(Matchers.contains((int) first)));
        list(WINDOW + "&status=CONFIRMED&unassigned=true").andExpect(jsonPath("$.data.totalElements").value(3));
        list(WINDOW + "&source=MOCK_OTA").andExpect(jsonPath("$.data.totalElements").value(0));
        list(WINDOW + "&status=CONFIRMED&size=2&page=1")
                .andExpect(jsonPath("$.data.content[*].id").value(Matchers.contains((int) third)))
                .andExpect(jsonPath("$.data.totalPages").value(2));
        list("status=DONE&size=500")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[*].field").value(Matchers.contains("status", "size")));
    }

    @Test
    @DisplayName("예약 상세: 게스트 가린 값, 타입, 요금제, 박별 요금, 폴리오, 취소 기한, 예약번호로 찾기")
    void detail() throws Exception {
        long id = data.create(admin, "2027-04-01", "2027-04-03", ReservationTestData.nextPhone());

        detail(id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.guest.nameKo").value("관리테스트"))
                .andExpect(jsonPath("$.data.guest.phone").value(Matchers.containsString("****")))
                .andExpect(jsonPath("$.data.guest.visitCount").value(0))
                .andExpect(jsonPath("$.data.roomType.code").value("STD"))
                .andExpect(jsonPath("$.data.bookedRoomType.code").value("STD"))
                .andExpect(jsonPath("$.data.upgraded").value(false))
                .andExpect(jsonPath("$.data.ratePlan.code").value("RT_FLEX"))
                .andExpect(jsonPath("$.data.nights").value(2))
                .andExpect(jsonPath("$.data.nightlyRates[*].roomAmount").value(Matchers.contains(101_000, 102_000)))
                .andExpect(jsonPath("$.data.totalAmount").value(203_000))
                .andExpect(jsonPath("$.data.folio.status").value("OPEN"))
                .andExpect(jsonPath("$.data.folio.prepaidAmount").value(203_000))
                .andExpect(jsonPath("$.data.folio.prepaidMethod").value("CARD"))
                .andExpect(jsonPath("$.data.folio.balance").value(-203_000))
                .andExpect(jsonPath("$.data.assignment").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.data.freeCancelDeadline").value("2027-03-29T23:59:00+09:00"))
                .andExpect(jsonPath("$.data.freeCancelDeadlinePassed").value(false))
                .andExpect(jsonPath("$.data.nameCheckNeeded").value(false))
                .andExpect(jsonPath("$.data.version").value(0));

        mockMvc.perform(get("/api/reservations/by-no/" + reservationNo(id)).session(admin))
                .andExpect(jsonPath("$.data.id").value((int) id));
        detail(Long.MAX_VALUE).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("C003"));
    }

    @Test
    @DisplayName("취소 견적: 기한 안은 전액 환불, 기한 지나면 첫 박 위약금, 환불 불가는 전액 위약금, 호텔 사정은 전액 환불")
    void cancelQuote() throws Exception {
        long id = data.create(admin, "2027-04-02", "2027-04-04", ReservationTestData.nextPhone());

        cancelQuote(id, false)
                .andExpect(jsonPath("$.data.prepaidAmount").value(205_000))
                .andExpect(jsonPath("$.data.penaltyBasis").value("NONE"))
                .andExpect(jsonPath("$.data.refundAmount").value(205_000))
                .andExpect(jsonPath("$.data.refundMethod").value("CARD"));

        jdbcTemplate.update("UPDATE reservation SET free_cancel_days = 200 WHERE id = ?", id);
        cancelQuote(id, false)
                .andExpect(jsonPath("$.data.deadlinePassed").value(true))
                .andExpect(jsonPath("$.data.penaltyBasis").value("FIRST_NIGHT"))
                .andExpect(jsonPath("$.data.penaltyAmount").value(102_000))
                .andExpect(jsonPath("$.data.refundAmount").value(103_000));
        cancelQuote(id, true)
                .andExpect(jsonPath("$.data.penaltyAmount").value(0))
                .andExpect(jsonPath("$.data.refundAmount").value(205_000));

        jdbcTemplate.update("UPDATE reservation SET cancel_policy = 'NON_REFUNDABLE', free_cancel_days = NULL"
                + " WHERE id = ?", id);
        cancelQuote(id, false)
                .andExpect(jsonPath("$.data.freeCancelDeadline").value(Matchers.nullValue()))
                .andExpect(jsonPath("$.data.penaltyBasis").value("FULL"))
                .andExpect(jsonPath("$.data.penaltyAmount").value(205_000))
                .andExpect(jsonPath("$.data.refundAmount").value(0));
    }

    @Test
    @DisplayName("예약 취소: 상태, 재고 반환, 폴리오 위약금과 환불 후 닫힘, 감사 로그, 변경 이력")
    void cancel_success() throws Exception {
        long id = data.create(admin, "2027-04-02", "2027-04-04", ReservationTestData.nextPhone());
        jdbcTemplate.update("UPDATE reservation SET free_cancel_days = 200 WHERE id = ?", id);
        assertThat(data.soldCount("2027-04-02")).isEqualTo(31);

        cancel(id, body("손님 일정 변경", false, 103_000, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.penaltyAmount").value(102_000))
                .andExpect(jsonPath("$.data.refundAmount").value(103_000))
                .andExpect(jsonPath("$.data.refundMethod").value("CARD"));

        assertThat(data.soldCount("2027-04-02")).isEqualTo(30);
        assertThat(data.soldCount("2027-04-03")).isEqualTo(30);
        assertThat(jdbcTemplate.queryForObject("SELECT cancel_reason FROM reservation WHERE id = ?", String.class, id))
                .isEqualTo("손님 일정 변경");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM folio WHERE reservation_id = ?", String.class, id))
                .isEqualTo("CLOSED");
        assertThat(jdbcTemplate.queryForList("""
                SELECT i.code FROM folio f JOIN folio_item i ON i.folio_id = f.id
                WHERE f.reservation_id = ? ORDER BY i.id
                """, String.class, id)).containsExactly("PREPAID", "CANCEL_FEE", "REFUND");
        assertThat(jdbcTemplate.queryForObject("""
                SELECT sum(i.amount) FROM folio f JOIN folio_item i ON i.folio_id = f.id WHERE f.reservation_id = ?
                """, Long.class, id)).isZero();

        mockMvc.perform(get("/api/reservations/%d/history".formatted(id)).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].action").value(Matchers.contains("STATUS_CHANGE", "CREATE")))
                .andExpect(jsonPath("$.data[0].actorType").value("USER"))
                .andExpect(jsonPath("$.data[0].actorName").value("reservation-manage"))
                .andExpect(jsonPath("$.data[0].reason").value("손님 일정 변경"))
                .andExpect(jsonPath("$.data[0].changes[0].field").value("status"))
                .andExpect(jsonPath("$.data[0].changes[0].before").value("CONFIRMED"))
                .andExpect(jsonPath("$.data[0].changes[0].after").value("CANCELLED"))
                .andExpect(jsonPath("$.data[0].targetType").value("RESERVATION"))
                .andExpect(jsonPath("$.data[1].changes[?(@.field == 'reservationNo')].before")
                        .value(Matchers.contains(Matchers.nullValue())));
    }

    @Test
    @DisplayName("호텔 사정 취소: 위약금 없이 전액 환불, 감사 로그 CANCEL_HOTEL_FAULT")
    void cancel_hotelFault() throws Exception {
        long id = data.create(admin, "2027-04-05", "2027-04-06", ReservationTestData.nextPhone());
        jdbcTemplate.update("UPDATE reservation SET cancel_policy = 'NON_REFUNDABLE', free_cancel_days = NULL"
                + " WHERE id = ?", id);

        cancel(id, body("오버부킹으로 다른 호텔 안내", true, 105_000, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.penaltyAmount").value(0))
                .andExpect(jsonPath("$.data.refundAmount").value(105_000));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT action FROM audit_log WHERE target_type = 'RESERVATION' AND target_id = ?"
                        + " ORDER BY id DESC LIMIT 1",
                String.class, id)).isEqualTo("CANCEL_HOTEL_FAULT");
    }

    @Test
    @DisplayName("예약 취소 거부: 버전 다름, 환불액 바뀜, 이미 취소, 투숙 중, OTA 예약, 사유 없음")
    void cancel_rejected() throws Exception {
        long id = data.create(admin, "2027-04-06", "2027-04-07", ReservationTestData.nextPhone());

        cancel(id, body("사유", false, 106_000, 3))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("C004"));
        cancel(id, body("사유", false, 1, 0))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("S019"));
        cancel(id, body(" ", false, 106_000, 0))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.data[0].field").value("reason"));
        Map<String, Object> noMethod = body("사유", false, 106_000, 0);
        noMethod.put("overbookingCaseId", 1);
        cancel(id, noMethod)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.data[0].field").value("overbookingMethod"));

        jdbcTemplate.update("UPDATE reservation SET status = 'IN_HOUSE' WHERE id = ?", id);
        cancel(id, body("사유", false, 106_000, 0))
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("S021"));
        jdbcTemplate.update("""
                UPDATE reservation SET status = 'CONFIRMED', source = 'MOCK_OTA', booking_route = NULL,
                       ota_reservation_no = 'SL-MANAGE-' || id
                WHERE id = ?
                """, id);
        cancelQuote(id, false)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("S020"));

        long other = data.create(admin, "2027-04-06", "2027-04-07", ReservationTestData.nextPhone());
        cancel(other, body("사유", false, 106_000, 0)).andExpect(status().isOk());
        cancel(other, body("사유", false, 106_000, 1))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("S001"));
    }

    @Test
    @DisplayName("동시 취소: 같은 예약을 5건이 동시에 취소해도 1건만 성공하고 재고는 한 번만 돌아온다")
    void cancel_concurrent() throws Exception {
        long id = data.create(admin, "2027-04-08", "2027-04-09", ReservationTestData.nextPhone());
        assertThat(data.soldCount("2027-04-08")).isEqualTo(31);

        ExecutorService executor = Executors.newFixedThreadPool(5);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < 5; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return cancel(id, body("동시 취소", false, 108_000, 0)).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get());
            }
            assertThat(statuses).filteredOn(code -> code == 200).hasSize(1);
            assertThat(statuses).filteredOn(code -> code == 409).hasSize(4);
        } finally {
            executor.shutdown();
        }
        assertThat(data.soldCount("2027-04-08")).isEqualTo(30);
    }

    @Test
    @DisplayName("예약 목록: 하우스키핑은 403")
    void search_housekeeping_forbidden() throws Exception {
        mockMvc.perform(get("/api/reservations").session(data.base.login("reservation-manage-hk", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }

    private ResultActions list(String query) throws Exception {
        return mockMvc.perform(get("/api/reservations?" + query).session(admin));
    }

    private ResultActions detail(long id) throws Exception {
        return mockMvc.perform(get("/api/reservations/" + id).session(admin));
    }

    private ResultActions cancelQuote(long id, boolean hotelFault) throws Exception {
        return mockMvc.perform(get("/api/reservations/%d/cancel-quote".formatted(id)).session(admin)
                .param("hotelFault", String.valueOf(hotelFault)));
    }

    private ResultActions cancel(long id, Map<String, Object> body) throws Exception {
        return mockMvc.perform(post("/api/reservations/%d/cancel".formatted(id)).session(admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body)));
    }

    private static Map<String, Object> body(String reason, boolean hotelFault, long expectedRefund, int version) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("reason", reason);
        body.put("hotelFault", hotelFault);
        body.put("expectedRefundAmount", expectedRefund);
        body.put("version", version);
        return body;
    }

    private String reservationNo(long id) {
        return jdbcTemplate.queryForObject("SELECT reservation_no FROM reservation WHERE id = ?", String.class, id);
    }
}
