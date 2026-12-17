package com.ssafy.hotelpms.sales.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.sales.roomtype.RoomTypeTestData;
import java.util.List;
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

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class InventoryCommandApiTest {

    private static final String ALL_DAYS = "[\"MON\",\"TUE\",\"WED\",\"THU\",\"FRI\",\"SAT\",\"SUN\"]";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    RoomTypeTestData data;
    MockHttpSession admin;
    long adminId;
    long typeId;

    @BeforeEach
    void setUp() {
        data = new RoomTypeTestData(jdbcTemplate);
        admin = data.login("inventory-cmd-admin", Role.ADMIN);
        adminId = data.userId("inventory-cmd-admin");
        data.resetBase();
        typeId = data.insertRoomType("T92", 92, "0.050", true);
        jdbcTemplate.update("""
                INSERT INTO inventory (room_type_id, stay_date, room_count, out_of_order_count, sold_count, stop_sell, min_stay)
                SELECT ?, d::date, 40, 0, 0, d::date = DATE '2026-12-05', 1
                FROM generate_series(DATE '2026-12-02', DATE '2026-12-10', interval '1 day') d
                """, typeId);
    }

    @AfterEach
    void tearDown() {
        data.deleteTestTypes();
    }

    @Test
    @DisplayName("판매 중지: 바뀐 날만 세고, 지난 날짜는 빼며, 감사 로그 한 행")
    void stopSell_updatesChangedDays() throws Exception {
        stopSell("2026-12-03", "2026-12-07", ALL_DAYS, "true")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updatedDates").value(3))
                .andExpect(jsonPath("$.data.skippedPastDates").value(Matchers.contains("2026-12-03")));

        assertThat(stopSellDates()).containsExactly("2026-12-04", "2026-12-05", "2026-12-06", "2026-12-07");
        assertThat(jdbcTemplate.queryForMap("""
                SELECT action, target_id,
                       jsonb_array_length(after -> 'days') AS days,
                       before -> 'days' -> 0 ->> 'stopSell' AS before_value,
                       after -> 'days' -> 1 ->> 'date' AS second_date,
                       after -> 'days' -> 1 ->> 'stopSell' AS after_value
                FROM audit_log WHERE target_type = 'INVENTORY' AND actor_id = ?
                ORDER BY id DESC LIMIT 1
                """, adminId))
                .containsEntry("action", "UPDATE")
                .containsEntry("target_id", typeId)
                .containsEntry("days", 3)
                .containsEntry("before_value", "false")
                .containsEntry("second_date", "2026-12-06")
                .containsEntry("after_value", "true");
    }

    @Test
    @DisplayName("판매 중지 끄기: 고른 요일만, 이미 같은 값이면 0일")
    void stopSell_off_weekdayFilter() throws Exception {
        stopSell("2026-12-04", "2026-12-10", "[\"SAT\"]", "false")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updatedDates").value(1));
        assertThat(stopSellDates()).isEmpty();

        long auditCount = auditCount();
        stopSell("2026-12-04", "2026-12-10", "[\"SAT\"]", "false")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updatedDates").value(0));
        assertThat(auditCount()).isEqualTo(auditCount);
    }

    @Test
    @DisplayName("최소 숙박: 바꾼 날짜 수와 값")
    void minStay_updates() throws Exception {
        minStay("2026-12-05", "2026-12-06", ALL_DAYS, "2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updatedDates").value(2))
                .andExpect(jsonPath("$.data.skippedPastDates").isEmpty());

        assertThat(jdbcTemplate.queryForList("""
                SELECT stay_date::text FROM inventory WHERE room_type_id = ? AND min_stay = 2 ORDER BY stay_date
                """, String.class, typeId)).containsExactly("2026-12-05", "2026-12-06");
    }

    @Test
    @DisplayName("오류: 최소 숙박 범위 밖 400, 모두 지난 날짜 S012, 재고 없는 날짜 S013, 없는 타입 404")
    void errors() throws Exception {
        minStay("2026-12-05", "2026-12-05", ALL_DAYS, "15")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("minStay"))
                .andExpect(jsonPath("$.data[0].message").value("1박에서 14박 사이로 입력하십시오"));
        minStay("2026-12-05", "2026-12-05", ALL_DAYS, "0")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("minStay"));
        stopSell("2026-12-02", "2026-12-03", ALL_DAYS, "true")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("S012"));
        stopSell("2026-12-09", "2026-12-12", ALL_DAYS, "true")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("S013"))
                .andExpect(jsonPath("$.data.dates").value(Matchers.contains("2026-12-11", "2026-12-12")));
        assertThat(stopSellDates()).containsExactly("2026-12-05");
        stopSell("2026-12-05", "2026-12-04", ALL_DAYS, "true")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("to"));
        stopSell("2026-12-04", "2026-12-05", ALL_DAYS, "null")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("stopSell"));
        mockMvc.perform(put("/api/inventory/stop-sell").session(admin).contentType(MediaType.APPLICATION_JSON)
                        .content(body("2026-12-04", "2026-12-05", ALL_DAYS, "stopSell", "true")
                                .replace("\"roomTypeId\":" + typeId, "\"roomTypeId\":-1")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
    }

    @Test
    @DisplayName("하우스키핑은 403")
    void housekeeping_forbidden() throws Exception {
        mockMvc.perform(put("/api/inventory/min-stay").session(data.login("inventory-cmd-hk", Role.HOUSEKEEPING))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("2026-12-04", "2026-12-05", ALL_DAYS, "minStay", "2")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }

    private ResultActions stopSell(String from, String to, String weekdays, String value) throws Exception {
        return mockMvc.perform(put("/api/inventory/stop-sell").session(admin).contentType(MediaType.APPLICATION_JSON)
                .content(body(from, to, weekdays, "stopSell", value)));
    }

    private ResultActions minStay(String from, String to, String weekdays, String value) throws Exception {
        return mockMvc.perform(put("/api/inventory/min-stay").session(admin).contentType(MediaType.APPLICATION_JSON)
                .content(body(from, to, weekdays, "minStay", value)));
    }

    private String body(String from, String to, String weekdays, String field, String value) {
        return """
                {"roomTypeId":%d,"from":"%s","to":"%s","weekdays":%s,"%s":%s}
                """.formatted(typeId, from, to, weekdays, field, value);
    }

    private List<String> stopSellDates() {
        return jdbcTemplate.queryForList("""
                SELECT stay_date::text FROM inventory WHERE room_type_id = ? AND stop_sell ORDER BY stay_date
                """, String.class, typeId);
    }

    private long auditCount() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM audit_log WHERE target_type = 'INVENTORY'", Long.class);
    }
}
