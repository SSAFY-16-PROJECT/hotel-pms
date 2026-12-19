package com.ssafy.hotelpms.sales.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.sales.roomtype.RoomTypeTestData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ReservationCreateApiTest {

    private static final AtomicInteger PHONE = new AtomicInteger();
    private static final String WINDOW = "stay_date BETWEEN DATE '2027-03-01' AND DATE '2027-03-10'";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    JsonMapper jsonMapper;

    RoomTypeTestData data;
    MockHttpSession admin;
    long stdId;
    long flexId;

    @BeforeEach
    void setUp() {
        data = new RoomTypeTestData(jdbcTemplate);
        admin = data.login("reservation-admin", Role.ADMIN);
        data.resetBase();
        data.ensureRatePlans();
        stdId = data.roomTypeId("STD");
        flexId = data.ratePlanId("RT_FLEX");
        jdbcTemplate.update("UPDATE room_type SET on_sale = true, max_occupancy = 3 WHERE id = ?", stdId);
        jdbcTemplate.update("UPDATE rate_plan SET on_sale = true, cancel_policy = 'FREE_CANCEL', free_cancel_days = 3"
                + " WHERE id = ?", flexId);
        clearWindow();
        for (int day = 1; day <= 4; day++) {
            inventory("2027-03-0" + day, 40, 0, 30, false, 1);
            rate("2027-03-0" + day, 150_000 + day * 1_000L);
        }
    }

    @AfterEach
    void tearDown() {
        clearWindow();
    }

    @Test
    @DisplayName("예약 생성: 예약번호, 박별 요금, 재고 차감, 게스트 생성, 폴리오 선결제, 감사 로그")
    void create_success() throws Exception {
        String phone = nextPhone();
        MvcResult result = create(UUID.randomUUID().toString(), body("2027-03-01", "2027-03-03", 2, 1, phone, 303_000))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reservationNo").value(Matchers.matchesPattern("R\\d{6}-\\d{4}")))
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.roomTypeId").value((int) stdId))
                .andExpect(jsonPath("$.data.totalAmount").value(303_000))
                .andExpect(jsonPath("$.data.version").value(0))
                .andExpect(jsonPath("$.data.nameCheckNeeded").value(false))
                .andReturn();
        long id = id(result);

        Map<String, Object> row = jdbcTemplate.queryForMap("""
                SELECT r.booked_guest_name, r.booked_room_type_id, r.source, r.booking_route, r.cancel_policy,
                       r.free_cancel_days, r.eta, r.special_request, r.created_by, g.phone, g.nationality
                FROM reservation r JOIN guest g ON g.id = r.guest_id WHERE r.id = ?
                """, id);
        assertThat(row.get("booked_guest_name")).isEqualTo("홍길동");
        assertThat(((Number) row.get("booked_room_type_id")).longValue()).isEqualTo(stdId);
        assertThat(row.get("source")).isEqualTo("FRONT");
        assertThat(row.get("booking_route")).isEqualTo("PHONE");
        assertThat(row.get("cancel_policy")).isEqualTo("FREE_CANCEL");
        assertThat(((Number) row.get("free_cancel_days")).intValue()).isEqualTo(3);
        assertThat(row.get("eta").toString()).isEqualTo("15:30:00");
        assertThat(row.get("special_request")).isEqualTo("높은 층 부탁");
        assertThat(((Number) row.get("created_by")).longValue()).isEqualTo(data.userId("reservation-admin"));
        assertThat(row.get("phone")).isEqualTo("+82" + phone.replace("-", "").substring(1));
        assertThat(row.get("nationality")).isEqualTo("KR");

        assertThat(jdbcTemplate.queryForList(
                "SELECT room_amount FROM reservation_night WHERE reservation_id = ? ORDER BY stay_date", Long.class, id))
                .containsExactly(151_000L, 152_000L);
        assertThat(soldCounts()).containsExactly(31, 31, 30, 30);
        assertThat(jdbcTemplate.queryForMap("""
                SELECT i.code, i.amount, i.method, i.business_date::text AS business_date
                FROM folio f JOIN folio_item i ON i.folio_id = f.id WHERE f.reservation_id = ?
                """, id))
                .containsEntry("code", "PREPAID")
                .containsEntry("amount", -303_000L)
                .containsEntry("method", "CARD")
                .containsEntry("business_date", "2026-12-04");
        String after = jdbcTemplate.queryForObject("""
                SELECT after::text FROM audit_log WHERE target_type = 'RESERVATION' AND target_id = ? AND action = 'CREATE'
                """, String.class, id);
        assertThat(after).contains("\"totalAmount\": 303000").doesNotContain(phone.substring(4, 8));
    }

    @Test
    @DisplayName("예약 생성: 같은 키 같은 내용은 처음 예약을 돌려주고, 다른 내용이면 409 C007")
    void create_idempotent() throws Exception {
        String key = UUID.randomUUID().toString();
        Map<String, Object> body = body("2027-03-01", "2027-03-02", 1, 0, nextPhone(), 151_000);
        long first = id(create(key, body).andExpect(status().isOk()).andReturn());
        long second = id(create(key, body).andExpect(status().isOk()).andReturn());

        assertThat(second).isEqualTo(first);
        assertThat(soldCounts()).containsExactly(31, 30, 30, 30);

        body.put("adults", 2);
        create(key, body)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("C007"))
                .andExpect(jsonPath("$.message").value("같은 요청을 다른 내용으로 보낼 수 없습니다. 화면을 새로 여십시오."));
    }

    @Test
    @DisplayName("동시 예약: 마지막 1실에 10건이 몰리면 1건만 성공하고 나머지는 S003")
    void create_concurrent_lastRoom() throws Exception {
        inventory("2027-03-05", 40, 0, 39, false, 1);
        rate("2027-03-05", 155_000);

        List<Integer> statuses = runConcurrently(10, index -> create(UUID.randomUUID().toString(),
                body("2027-03-05", "2027-03-06", 1, 0, nextPhone(), 155_000)));

        assertThat(statuses).filteredOn(code -> code == 200).hasSize(1);
        assertThat(statuses).filteredOn(code -> code == 422).hasSize(9);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT sold_count FROM inventory WHERE room_type_id = ? AND stay_date = DATE '2027-03-05'",
                Integer.class, stdId)).isEqualTo(40);
    }

    @Test
    @DisplayName("동시 예약: 같은 키로 5건이 동시에 와도 예약은 1건")
    void create_concurrent_sameKey() throws Exception {
        String key = UUID.randomUUID().toString();
        Map<String, Object> body = body("2027-03-03", "2027-03-04", 1, 0, nextPhone(), 153_000);

        List<Integer> statuses = runConcurrently(5, index -> create(key, body));

        assertThat(statuses).containsOnly(200);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM reservation WHERE idempotency_key = ?",
                Integer.class, key)).isEqualTo(1);
        assertThat(soldCounts()).containsExactly(30, 30, 31, 30);
    }

    @Test
    @DisplayName("예약 생성: 같은 번호 게스트가 있으면 그 게스트에 연결하고, 이름이 다르면 이름 확인 필요")
    void create_existingPhone_nameCheck() throws Exception {
        String phone = nextPhone();
        long first = guestOf(id(create(UUID.randomUUID().toString(),
                body("2027-03-01", "2027-03-02", 1, 0, phone, 151_000)).andReturn()));

        Map<String, Object> body = body("2027-03-01", "2027-03-02", 1, 0, phone, 151_000);
        guest(body).put("nameKo", "김철수");
        MvcResult result = create(UUID.randomUUID().toString(), body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nameCheckNeeded").value(true))
                .andReturn();

        assertThat(guestOf(id(result))).isEqualTo(first);
        assertThat(jdbcTemplate.queryForObject("SELECT booked_guest_name FROM reservation WHERE id = ?",
                String.class, id(result))).isEqualTo("김철수");
    }

    @Test
    @DisplayName("예약 생성: 고른 기존 게스트로 예약하고, 없는 게스트면 404")
    void create_selectedGuest() throws Exception {
        long guestId = guestOf(id(create(UUID.randomUUID().toString(),
                body("2027-03-01", "2027-03-02", 1, 0, nextPhone(), 151_000)).andReturn()));
        Map<String, Object> body = body("2027-03-02", "2027-03-03", 1, 0, null, 152_000);
        Map<String, Object> guest = guest(body);
        guest.clear();
        guest.put("guestId", guestId);

        MvcResult result = create(UUID.randomUUID().toString(), body).andExpect(status().isOk()).andReturn();
        assertThat(guestOf(id(result))).isEqualTo(guestId);

        guest.put("guestId", Long.MAX_VALUE);
        create(UUID.randomUUID().toString(), body)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
    }

    @Test
    @DisplayName("예약 생성: 판매 중지, 최소 숙박, 인원 초과, 매진, 요금 변경, 요금 없음, 판매 중단")
    void create_rejected() throws Exception {
        jdbcTemplate.update("UPDATE inventory SET stop_sell = true WHERE room_type_id = ? AND stay_date = DATE '2027-03-02'",
                stdId);
        create(UUID.randomUUID().toString(), body("2027-03-01", "2027-03-03", 1, 0, nextPhone(), 303_000))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("S014"))
                .andExpect(jsonPath("$.data.dates").value(Matchers.contains("2027-03-02")));

        jdbcTemplate.update("UPDATE inventory SET min_stay = 3 WHERE room_type_id = ? AND stay_date = DATE '2027-03-03'",
                stdId);
        create(UUID.randomUUID().toString(), body("2027-03-03", "2027-03-05", 1, 0, nextPhone(), 307_000))
                .andExpect(jsonPath("$.code").value("S015"))
                .andExpect(jsonPath("$.message").value("최소 3박부터 예약할 수 있습니다."));

        create(UUID.randomUUID().toString(), body("2027-03-04", "2027-03-05", 2, 2, nextPhone(), 154_000))
                .andExpect(jsonPath("$.code").value("S016"))
                .andExpect(jsonPath("$.message").value("이 객실 타입의 최대 인원은 3명입니다"));

        jdbcTemplate.update("UPDATE inventory SET out_of_order_count = 10 WHERE room_type_id = ? AND stay_date = DATE '2027-03-04'",
                stdId);
        create(UUID.randomUUID().toString(), body("2027-03-04", "2027-03-05", 1, 0, nextPhone(), 154_000))
                .andExpect(jsonPath("$.code").value("S003"))
                .andExpect(jsonPath("$.data.dates").value(Matchers.contains("2027-03-04")));

        create(UUID.randomUUID().toString(), body("2027-03-01", "2027-03-02", 1, 0, nextPhone(), 150_000))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("S019"));

        inventory("2027-03-06", 40, 0, 0, false, 1);
        create(UUID.randomUUID().toString(), body("2027-03-06", "2027-03-08", 1, 0, nextPhone(), 300_000))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("S018"))
                .andExpect(jsonPath("$.data.dates").value(Matchers.contains("2027-03-07")));

        jdbcTemplate.update("UPDATE rate_plan SET on_sale = false WHERE id = ?", flexId);
        create(UUID.randomUUID().toString(), body("2027-03-01", "2027-03-02", 1, 0, nextPhone(), 151_000))
                .andExpect(jsonPath("$.code").value("S017"));
        jdbcTemplate.update("UPDATE rate_plan SET on_sale = true WHERE id = ?", flexId);

        assertThat(soldCounts()).containsExactly(30, 30, 30, 30);
    }

    @Test
    @DisplayName("예약 생성: 키 없음, 이름과 연락처 없음, 이메일 형식, 결제 미확인, 영업일 이전은 400")
    void create_invalid() throws Exception {
        Map<String, Object> body = body("2026-12-03", "2026-12-04", 0, 0, null, 151_000);
        guest(body).put("nameKo", " ");
        guest(body).put("nameEn", null);
        body.put("paymentConfirmed", false);
        body.put("eta", "15:10");
        create(null, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[*].field").value(Matchers.contains("Idempotency-Key", "checkInDate",
                        "adults", "eta", "paymentConfirmed", "guest.name", "guest.phone")))
                .andExpect(jsonPath("$.data[5].message").value("한글 이름과 영문 이름 중 하나 이상 입력하십시오"))
                .andExpect(jsonPath("$.data[6].message").value("연락처를 입력하십시오"));

        Map<String, Object> badEmail = body("2027-03-01", "2027-03-02", 1, 0, nextPhone(), 151_000);
        guest(badEmail).put("email", "not-an-email");
        create(UUID.randomUUID().toString(), badEmail)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("guest.email"))
                .andExpect(jsonPath("$.data[0].message").value("이메일 형식이 올바르지 않습니다"));
    }

    @Test
    @DisplayName("예약 생성: 하우스키핑은 403")
    void create_housekeeping_forbidden() throws Exception {
        mockMvc.perform(post("/api/reservations").session(data.login("reservation-hk", Role.HOUSEKEEPING))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(
                                body("2027-03-01", "2027-03-02", 1, 0, nextPhone(), 151_000))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }

    private ResultActions create(String key, Map<String, Object> body) throws Exception {
        var request = post("/api/reservations").session(admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body));
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mockMvc.perform(request);
    }

    private List<Integer> runConcurrently(int count, ThrowingFunction call) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(count);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int index = i;
                Callable<Integer> task = () -> {
                    start.await();
                    return call.apply(index).andReturn().getResponse().getStatus();
                };
                futures.add(executor.submit(task));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get());
            }
            return statuses;
        } finally {
            executor.shutdown();
        }
    }

    private Map<String, Object> body(String checkIn, String checkOut, int adults, int children, String phone,
            long expectedTotal) {
        Map<String, Object> guest = new LinkedHashMap<>();
        guest.put("nameKo", "홍길동");
        guest.put("nameEn", "Hong Gildong");
        guest.put("phone", phone);
        guest.put("email", "hong@example.com");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("roomTypeId", stdId);
        body.put("ratePlanId", flexId);
        body.put("checkInDate", checkIn);
        body.put("checkOutDate", checkOut);
        body.put("adults", adults);
        body.put("children", children);
        body.put("guest", guest);
        body.put("eta", "15:30");
        body.put("bookingRoute", "PHONE");
        body.put("specialRequest", "높은 층 부탁");
        body.put("paymentMethod", "CARD");
        body.put("paymentConfirmed", true);
        body.put("expectedTotalAmount", expectedTotal);
        return body;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> guest(Map<String, Object> body) {
        return (Map<String, Object>) body.get("guest");
    }

    private long id(MvcResult result) throws Exception {
        return jsonMapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asLong();
    }

    private long guestOf(long reservationId) {
        return jdbcTemplate.queryForObject("SELECT guest_id FROM reservation WHERE id = ?", Long.class, reservationId);
    }

    private List<Integer> soldCounts() {
        return jdbcTemplate.queryForList("""
                SELECT sold_count FROM inventory
                WHERE room_type_id = ? AND stay_date BETWEEN DATE '2027-03-01' AND DATE '2027-03-04'
                ORDER BY stay_date
                """, Integer.class, stdId);
    }

    private static String nextPhone() {
        return "010-7731-%04d".formatted(PHONE.incrementAndGet());
    }

    private void inventory(String date, int roomCount, int outOfOrder, int sold, boolean stopSell, int minStay) {
        jdbcTemplate.update("""
                INSERT INTO inventory (room_type_id, stay_date, room_count, out_of_order_count, sold_count,
                                       stop_sell, min_stay)
                VALUES (?, ?::date, ?, ?, ?, ?, ?)
                """, stdId, date, roomCount, outOfOrder, sold, stopSell, minStay);
    }

    private void rate(String date, long amount) {
        jdbcTemplate.update("INSERT INTO daily_rate (room_type_id, rate_plan_id, stay_date, amount) VALUES (?, ?, ?::date, ?)",
                stdId, flexId, date, amount);
    }

    private void clearWindow() {
        jdbcTemplate.update("DELETE FROM daily_rate WHERE room_type_id = ? AND " + WINDOW, stdId);
        jdbcTemplate.update("DELETE FROM inventory WHERE room_type_id = ? AND " + WINDOW, stdId);
    }

    @FunctionalInterface
    private interface ThrowingFunction {
        ResultActions apply(int index) throws Exception;
    }
}
