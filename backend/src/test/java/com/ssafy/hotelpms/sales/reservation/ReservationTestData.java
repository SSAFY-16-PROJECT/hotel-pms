package com.ssafy.hotelpms.sales.reservation;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.ssafy.hotelpms.sales.roomtype.RoomTypeTestData;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

class ReservationTestData {

    private static final AtomicInteger PHONE = new AtomicInteger();

    private final JdbcTemplate jdbcTemplate;
    private final MockMvc mockMvc;
    private final JsonMapper jsonMapper;
    private final String windowFrom;
    private final String windowTo;
    final RoomTypeTestData base;
    long stdId;
    long supId;
    long flexId;

    ReservationTestData(JdbcTemplate jdbcTemplate, MockMvc mockMvc, JsonMapper jsonMapper, String windowFrom,
            String windowTo) {
        this.jdbcTemplate = jdbcTemplate;
        this.mockMvc = mockMvc;
        this.jsonMapper = jsonMapper;
        this.windowFrom = windowFrom;
        this.windowTo = windowTo;
        this.base = new RoomTypeTestData(jdbcTemplate);
    }

    void prepare(long baseAmount) {
        base.resetBase();
        base.ensureRatePlans();
        stdId = base.roomTypeId("STD");
        supId = base.roomTypeId("SUP");
        flexId = base.ratePlanId("RT_FLEX");
        jdbcTemplate.update("UPDATE room_type SET on_sale = true, max_occupancy = 3 WHERE id = ?", stdId);
        jdbcTemplate.update("UPDATE rate_plan SET on_sale = true, cancel_policy = 'FREE_CANCEL', free_cancel_days = 3"
                + " WHERE id = ?", flexId);
        clear();
        LocalDate to = LocalDate.parse(windowTo);
        int day = 0;
        for (LocalDate date = LocalDate.parse(windowFrom); !date.isAfter(to); date = date.plusDays(1)) {
            day++;
            for (long typeId : new long[] {stdId, supId}) {
                jdbcTemplate.update("""
                        INSERT INTO inventory (room_type_id, stay_date, room_count, out_of_order_count, sold_count,
                                               stop_sell, min_stay)
                        VALUES (?, ?, 40, 0, 30, false, 1)
                        """, typeId, date);
                long amount = baseAmount + day * 1_000L + (typeId == supId ? 50_000L : 0L);
                jdbcTemplate.update("INSERT INTO daily_rate (room_type_id, rate_plan_id, stay_date, amount)"
                        + " VALUES (?, ?, ?, ?)", typeId, flexId, date, amount);
            }
        }
    }

    void clear() {
        String window = " AND stay_date BETWEEN '%s'::date AND '%s'::date".formatted(windowFrom, windowTo);
        for (long typeId : new long[] {stdId, supId}) {
            jdbcTemplate.update("DELETE FROM daily_rate WHERE room_type_id = ?" + window, typeId);
            jdbcTemplate.update("DELETE FROM inventory WHERE room_type_id = ?" + window, typeId);
        }
    }

    long create(MockHttpSession session, String checkIn, String checkOut, String phone) throws Exception {
        long total = jdbcTemplate.queryForObject("""
                SELECT sum(amount) FROM daily_rate
                WHERE room_type_id = ? AND rate_plan_id = ? AND stay_date >= ?::date AND stay_date < ?::date
                """, Long.class, stdId, flexId, checkIn, checkOut);
        Map<String, Object> guest = new LinkedHashMap<>();
        guest.put("nameKo", "관리테스트");
        guest.put("phone", phone);
        guest.put("email", "manage@example.com");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("roomTypeId", stdId);
        body.put("ratePlanId", flexId);
        body.put("checkInDate", checkIn);
        body.put("checkOutDate", checkOut);
        body.put("adults", 2);
        body.put("children", 0);
        body.put("guest", guest);
        body.put("paymentMethod", "CARD");
        body.put("paymentConfirmed", true);
        body.put("expectedTotalAmount", total);
        String response = mockMvc.perform(post("/api/reservations").session(session)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(body)))
                .andReturn().getResponse().getContentAsString();
        return jsonMapper.readTree(response).path("data").path("id").asLong();
    }

    int soldCount(String date) {
        return soldCount(stdId, date);
    }

    int soldCount(long typeId, String date) {
        return jdbcTemplate.queryForObject(
                "SELECT sold_count FROM inventory WHERE room_type_id = ? AND stay_date = ?::date",
                Integer.class, typeId, date);
    }

    static String nextPhone() {
        return "010-6620-%04d".formatted(PHONE.incrementAndGet());
    }
}
