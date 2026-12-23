package com.ssafy.hotelpms.sales.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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
class ReservationChangeApiTest {

    private static final String ROOM_NO = "T951";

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
        data = new ReservationTestData(jdbcTemplate, mockMvc, jsonMapper, "2027-05-01", "2027-05-15");
        admin = data.base.login("reservation-change", Role.ADMIN);
        data.prepare(100_000);
        jdbcTemplate.update("""
                UPDATE reservation SET status = 'CANCELLED', cancelled_at = now(), cancel_reason = 'test'
                WHERE check_in_date BETWEEN DATE '2027-05-01' AND DATE '2027-05-15' AND status <> 'CANCELLED'
                """);
        removeTestRoom();
    }

    @AfterEach
    void tearDown() {
        removeTestRoom();
        data.clear();
    }

    @Test
    @DisplayName("기간 연장: 기존 박은 그대로, 새 박은 현재 요금, 차액 추가 선결제, 재고와 배정 기간이 따라감")
    void change_extend() throws Exception {
        long id = data.create(admin, "2027-05-02", "2027-05-04", ReservationTestData.nextPhone());
        assign(id, data.stdId, "2027-05-02", "2027-05-04");

        quote(id, "2027-05-02", "2027-05-05", 2, 0, data.stdId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.current.totalAmount").value(205_000))
                .andExpect(jsonPath("$.data.nightRows[*].kind").value(Matchers.contains("KEPT", "KEPT", "NEW")))
                .andExpect(jsonPath("$.data.nightRows[2].amount").value(104_000))
                .andExpect(jsonPath("$.data.newTotalAmount").value(309_000))
                .andExpect(jsonPath("$.data.difference").value(104_000))
                .andExpect(jsonPath("$.data.additionalPrepaidAmount").value(104_000))
                .andExpect(jsonPath("$.data.refundAmount").value(0))
                .andExpect(jsonPath("$.data.assignment.roomNo").value(ROOM_NO))
                .andExpect(jsonPath("$.data.assignment.effect").value("MOVE_DATES"))
                .andExpect(jsonPath("$.data.roomTypeOptions[?(@.code == 'STD')].available").value(10))
                .andExpect(jsonPath("$.data.changeable").value(true))
                .andExpect(jsonPath("$.data.blockCode").value(Matchers.nullValue()));

        change(id, body("2027-05-02", "2027-05-05", 2, 0, data.stdId, 309_000, 0, "CARD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkOutDate").value("2027-05-05"))
                .andExpect(jsonPath("$.data.totalAmount").value(309_000))
                .andExpect(jsonPath("$.data.version").value(1))
                .andExpect(jsonPath("$.data.additionalPrepaidAmount").value(104_000))
                .andExpect(jsonPath("$.data.assignmentEffect").value("MOVE_DATES"));

        assertThat(data.soldCount("2027-05-04")).isEqualTo(31);
        assertThat(jdbcTemplate.queryForList("SELECT room_amount FROM reservation_night WHERE reservation_id = ?"
                + " ORDER BY stay_date", Long.class, id)).containsExactly(102_000L, 103_000L, 104_000L);
        assertThat(folioCodes(id)).containsExactly("PREPAID", "PREPAID");
        assertThat(jdbcTemplate.queryForObject("SELECT end_date::text FROM room_assignment"
                + " WHERE reservation_id = ? AND released_at IS NULL", String.class, id)).isEqualTo("2027-05-05");
        mockMvc.perform(get("/api/reservations/%d/history".formatted(id)).session(admin))
                .andExpect(jsonPath("$.data[?(@.action == 'UPDATE')].changes[*].field")
                        .value(Matchers.containsInAnyOrder("checkOutDate", "totalAmount")));
    }

    @Test
    @DisplayName("기간 단축: 기한 안이면 차액 환불, 기한 지나면 첫 박 위약금, 환불 불가는 전액 위약금")
    void change_shorten() throws Exception {
        long id = data.create(admin, "2027-05-06", "2027-05-09", ReservationTestData.nextPhone());

        quote(id, "2027-05-06", "2027-05-08", 2, 0, data.stdId)
                .andExpect(jsonPath("$.data.nightRows[*].kind").value(Matchers.contains("KEPT", "KEPT", "REMOVED")))
                .andExpect(jsonPath("$.data.difference").value(-108_000))
                .andExpect(jsonPath("$.data.refundAmount").value(108_000))
                .andExpect(jsonPath("$.data.penaltyAmount").value(0));

        jdbcTemplate.update("UPDATE reservation SET free_cancel_days = 200 WHERE id = ?", id);
        quote(id, "2027-05-07", "2027-05-08", 2, 0, data.stdId)
                .andExpect(jsonPath("$.data.deadlinePassed").value(true))
                .andExpect(jsonPath("$.data.difference").value(-214_000))
                .andExpect(jsonPath("$.data.penaltyAmount").value(106_000))
                .andExpect(jsonPath("$.data.refundAmount").value(108_000));
        jdbcTemplate.update("UPDATE reservation SET cancel_policy = 'NON_REFUNDABLE', free_cancel_days = NULL"
                + " WHERE id = ?", id);
        quote(id, "2027-05-06", "2027-05-08", 2, 0, data.stdId)
                .andExpect(jsonPath("$.data.penaltyAmount").value(108_000))
                .andExpect(jsonPath("$.data.refundAmount").value(0));

        jdbcTemplate.update("UPDATE reservation SET cancel_policy = 'FREE_CANCEL', free_cancel_days = 3"
                + " WHERE id = ?", id);
        change(id, body("2027-05-06", "2027-05-08", 2, 0, data.stdId, 213_000, 0, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refundAmount").value(108_000))
                .andExpect(jsonPath("$.data.refundMethod").value("CARD"));
        assertThat(data.soldCount("2027-05-08")).isEqualTo(30);
        assertThat(folioCodes(id)).containsExactly("PREPAID", "REFUND");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM folio WHERE reservation_id = ?", String.class, id))
                .isEqualTo("OPEN");
    }

    @Test
    @DisplayName("타입 변경: 모든 박을 새 타입 요금으로, 옛 타입 재고 반환, 배정 해제")
    void change_roomType() throws Exception {
        long id = data.create(admin, "2027-05-10", "2027-05-12", ReservationTestData.nextPhone());
        assign(id, data.stdId, "2027-05-10", "2027-05-12");

        quote(id, "2027-05-10", "2027-05-12", 2, 0, data.supId)
                .andExpect(jsonPath("$.data.nightRows[*].kind")
                        .value(Matchers.contains("REMOVED", "NEW", "REMOVED", "NEW")))
                .andExpect(jsonPath("$.data.newTotalAmount").value(321_000))
                .andExpect(jsonPath("$.data.assignment.effect").value("RELEASE"))
                .andExpect(jsonPath("$.data.assignment.releaseReason").value("TYPE_CHANGED"));

        change(id, body("2027-05-10", "2027-05-12", 2, 0, data.supId, 321_000, 0, "CASH"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomTypeId").value((int) data.supId))
                .andExpect(jsonPath("$.data.assignmentEffect").value("RELEASE"));

        assertThat(data.soldCount(data.stdId, "2027-05-10")).isEqualTo(30);
        assertThat(data.soldCount(data.supId, "2027-05-10")).isEqualTo(31);
        assertThat(jdbcTemplate.queryForObject("SELECT booked_room_type_id FROM reservation WHERE id = ?",
                Long.class, id)).isEqualTo(data.supId);
        assertThat(jdbcTemplate.queryForList("SELECT room_amount FROM reservation_night WHERE reservation_id = ?"
                + " ORDER BY stay_date", Long.class, id)).containsExactly(160_000L, 161_000L);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM room_assignment"
                + " WHERE reservation_id = ? AND released_at IS NULL", Integer.class, id)).isZero();
    }

    @Test
    @DisplayName("업그레이드한 예약: 타입을 안 바꾸면 처음 예약한 타입이 남고, 타입을 바꾸면 함께 바뀐다")
    void change_upgradedReservation_keepsBookedRoomType() throws Exception {
        long id = data.create(admin, "2027-05-10", "2027-05-12", ReservationTestData.nextPhone());
        jdbcTemplate.update("UPDATE reservation SET room_type_id = ? WHERE id = ?", data.supId, id);

        change(id, body("2027-05-10", "2027-05-12", 2, 1, data.supId, 221_000, 0, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomTypeId").value((int) data.supId));
        assertThat(bookedRoomTypeId(id)).isEqualTo(data.stdId);
        mockMvc.perform(get("/api/reservations/" + id).session(admin))
                .andExpect(jsonPath("$.data.upgraded").value(true))
                .andExpect(jsonPath("$.data.bookedRoomType.code").value("STD"));

        quote(id, "2027-05-10", "2027-05-13", 2, 1, data.supId)
                .andExpect(jsonPath("$.data.nightRows[2].kind").value("NEW"))
                .andExpect(jsonPath("$.data.nightRows[2].amount").value(112_000))
                .andExpect(jsonPath("$.data.additionalPrepaidAmount").value(112_000))
                .andExpect(jsonPath("$.data.changeable").value(true));

        change(id, body("2027-05-10", "2027-05-12", 2, 1, data.stdId, 221_000, 1, null))
                .andExpect(status().isOk());
        assertThat(bookedRoomTypeId(id)).isEqualTo(data.stdId);
        mockMvc.perform(get("/api/reservations/" + id).session(admin))
                .andExpect(jsonPath("$.data.upgraded").value(false));
    }

    @Test
    @DisplayName("변경 막힘: 판매 중지, 남은 객실 없음, 인원 초과는 견적에서 사유로, 저장은 오류로 막고 예약은 그대로")
    void change_blocked() throws Exception {
        long id = data.create(admin, "2027-05-03", "2027-05-04", ReservationTestData.nextPhone());

        jdbcTemplate.update("UPDATE inventory SET stop_sell = true WHERE room_type_id = ? AND stay_date = '2027-05-04'",
                data.stdId);
        quote(id, "2027-05-03", "2027-05-05", 2, 0, data.stdId)
                .andExpect(jsonPath("$.data.changeable").value(false))
                .andExpect(jsonPath("$.data.blockCode").value("S014"));

        jdbcTemplate.update("UPDATE inventory SET stop_sell = false, sold_count = 40 WHERE room_type_id = ?"
                + " AND stay_date = '2027-05-04'", data.stdId);
        quote(id, "2027-05-03", "2027-05-05", 2, 0, data.stdId)
                .andExpect(jsonPath("$.data.blockCode").value("S003"))
                .andExpect(jsonPath("$.data.blockMessage").value("새 조건에 남은 객실이 없습니다. 기존 예약은 그대로입니다."))
                .andExpect(jsonPath("$.data.roomTypeOptions[?(@.code == 'STD')].selectable").value(false));
        change(id, body("2027-05-03", "2027-05-05", 2, 0, data.stdId, 207_000, 0, "CARD"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("S003"))
                .andExpect(jsonPath("$.data.dates[0]").value("2027-05-04"));
        assertThat(jdbcTemplate.queryForObject("SELECT check_out_date::text FROM reservation WHERE id = ?",
                String.class, id)).isEqualTo("2027-05-04");

        quote(id, "2027-05-03", "2027-05-04", 3, 1, data.stdId)
                .andExpect(jsonPath("$.data.blockCode").value("S016"));
    }

    @Test
    @DisplayName("변경 거부: 바뀐 값 없음, 버전 다름, 총액 바뀜, 결제 수단 없음, 지난 날짜, OTA 예약")
    void change_rejected() throws Exception {
        long id = data.create(admin, "2027-05-05", "2027-05-06", ReservationTestData.nextPhone());

        change(id, body("2027-05-05", "2027-05-06", 2, 0, data.stdId, 105_000, 0, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("checkInDate"))
                .andExpect(jsonPath("$.data[0].message").value("바뀐 내용이 없습니다"));
        change(id, body("2027-05-05", "2027-05-07", 2, 0, data.stdId, 211_000, 5, "CARD"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("C004"));
        change(id, body("2027-05-05", "2027-05-07", 2, 0, data.stdId, 1, 0, "CARD"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("S019"));
        change(id, body("2027-05-05", "2027-05-07", 2, 0, data.stdId, 211_000, 0, null))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.data[0].field").value("paymentMethod"));
        change(id, body("2020-01-01", "2020-01-01", 0, 0, data.stdId, 211_000, 0, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[*].field")
                        .value(Matchers.contains("checkInDate", "checkOutDate", "adults")));

        jdbcTemplate.update("UPDATE reservation SET source = 'MOCK_OTA', booking_route = NULL,"
                + " ota_reservation_no = 'SL-CHANGE-' || id WHERE id = ?", id);
        quote(id, "2027-05-05", "2027-05-07", 2, 0, data.stdId)
                .andExpect(status().isUnprocessableContent()).andExpect(jsonPath("$.code").value("S020"));
    }

    @Test
    @DisplayName("동시 변경: 두 예약이 마지막 1실로 동시에 연장하면 1건만 성공한다")
    void change_concurrent_lastRoom() throws Exception {
        long first = data.create(admin, "2027-05-13", "2027-05-14", ReservationTestData.nextPhone());
        long second = data.create(admin, "2027-05-13", "2027-05-14", ReservationTestData.nextPhone());
        jdbcTemplate.update("UPDATE inventory SET sold_count = 39 WHERE room_type_id = ? AND stay_date = '2027-05-14'",
                data.stdId);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        try {
            for (long id : new long[] {first, second}) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return change(id, body("2027-05-13", "2027-05-15", 2, 0, data.stdId, 227_000, 0, "CARD"))
                            .andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get());
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 422);
        } finally {
            executor.shutdown();
        }
        assertThat(data.soldCount("2027-05-14")).isEqualTo(40);
    }

    private void assign(long reservationId, long roomTypeId, String start, String end) {
        long roomId = jdbcTemplate.queryForObject("""
                INSERT INTO room (room_no, floor, room_type_id, hk_status, active)
                VALUES (?, 9, ?, 'CLEAN', true) RETURNING id
                """, Long.class, ROOM_NO, roomTypeId);
        jdbcTemplate.update("""
                INSERT INTO room_assignment (reservation_id, room_id, start_date, end_date, assigned_at)
                VALUES (?, ?, ?::date, ?::date, now())
                """, reservationId, roomId, start, end);
    }

    private void removeTestRoom() {
        jdbcTemplate.update("DELETE FROM room_assignment WHERE room_id IN (SELECT id FROM room WHERE room_no = ?)",
                ROOM_NO);
        jdbcTemplate.update("DELETE FROM room WHERE room_no = ?", ROOM_NO);
    }

    private long bookedRoomTypeId(long id) {
        return jdbcTemplate.queryForObject("SELECT booked_room_type_id FROM reservation WHERE id = ?", Long.class, id);
    }

    private List<String> folioCodes(long id) {
        return jdbcTemplate.queryForList("""
                SELECT i.code FROM folio f JOIN folio_item i ON i.folio_id = f.id
                WHERE f.reservation_id = ? ORDER BY i.id
                """, String.class, id);
    }

    private ResultActions quote(long id, String checkIn, String checkOut, int adults, int children, long typeId)
            throws Exception {
        return mockMvc.perform(get("/api/reservations/%d/change-quote".formatted(id)).session(admin)
                .param("checkInDate", checkIn).param("checkOutDate", checkOut)
                .param("adults", String.valueOf(adults)).param("children", String.valueOf(children))
                .param("roomTypeId", String.valueOf(typeId)));
    }

    private ResultActions change(long id, Map<String, Object> body) throws Exception {
        return mockMvc.perform(patch("/api/reservations/" + id).session(admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(body)));
    }

    private static Map<String, Object> body(String checkIn, String checkOut, int adults, int children, long typeId,
            long expectedTotal, int version, String paymentMethod) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("checkInDate", checkIn);
        body.put("checkOutDate", checkOut);
        body.put("adults", adults);
        body.put("children", children);
        body.put("roomTypeId", typeId);
        body.put("paymentMethod", paymentMethod);
        body.put("expectedNewTotalAmount", expectedTotal);
        body.put("version", version);
        return body;
    }
}
