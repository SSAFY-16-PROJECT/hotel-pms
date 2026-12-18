package com.ssafy.hotelpms.sales.rate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
class RateBulkApiTest {

    private static final String ALL_DAYS = "[\"MON\",\"TUE\",\"WED\",\"THU\",\"FRI\",\"SAT\",\"SUN\"]";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    RoomTypeTestData data;
    MockHttpSession admin;
    long adminId;
    long typeId;
    long flexId;
    long nrId;

    @BeforeEach
    void setUp() {
        data = new RoomTypeTestData(jdbcTemplate);
        admin = data.login("rate-bulk-admin", Role.ADMIN);
        adminId = data.userId("rate-bulk-admin");
        data.resetBase();
        data.ensureRatePlans();
        flexId = data.ratePlanId("RT_FLEX");
        nrId = data.ratePlanId("RT_NR");
        typeId = data.insertRoomType("T91", 91, "0.050", true);
        jdbcTemplate.update("""
                INSERT INTO inventory (room_type_id, stay_date, room_count, out_of_order_count, sold_count, stop_sell, min_stay)
                SELECT ?, d::date, 40, 0, 0, false, 1 FROM generate_series(DATE '2026-12-02', DATE '2026-12-10', interval '1 day') d
                """, typeId);
        for (long planId : data.ratePlanIds()) {
            jdbcTemplate.update("""
                    INSERT INTO daily_rate (room_type_id, rate_plan_id, stay_date, amount)
                    SELECT ?, ?, stay_date, ? FROM inventory WHERE room_type_id = ?
                    """, typeId, planId, planId == nrId ? 107_000 : 119_000, typeId);
        }
    }

    @AfterEach
    void tearDown() {
        data.deleteTestTypes();
    }

    @Test
    @DisplayName("미리보기: 금액 지정, 지난 날짜는 빼고 알려 주며 저장하지 않는다")
    void preview_set_skipsPastDates() throws Exception {
        preview(body("2026-12-02", "2026-12-07", ALL_DAYS, "[" + flexId + "]", "SET", "150000", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(4))
                .andExpect(jsonPath("$.data.rows[*].date")
                        .value(Matchers.contains("2026-12-04", "2026-12-05", "2026-12-06", "2026-12-07")))
                .andExpect(jsonPath("$.data.rows[0].ratePlanId").value(flexId))
                .andExpect(jsonPath("$.data.rows[0].ratePlanName").value("무료 취소"))
                .andExpect(jsonPath("$.data.rows[0].currentAmount").value(119_000))
                .andExpect(jsonPath("$.data.rows[0].newAmount").value(150_000))
                .andExpect(jsonPath("$.data.skippedPastDates").value(Matchers.contains("2026-12-02", "2026-12-03")));

        assertThat(amount(flexId, "2026-12-04")).isEqualTo(119_000);
    }

    @Test
    @DisplayName("미리보기: 요금제를 비우면 전체, 요일 필터, % 결과는 천 원 반올림, 날짜 → 요금제 순")
    void preview_percent_allPlans() throws Exception {
        List<Long> planIds = data.ratePlanIds();
        preview(body("2026-12-04", "2026-12-10", "[\"SAT\",\"SUN\"]", null, "PERCENT", null, "0.10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(planIds.size() * 2))
                .andExpect(jsonPath("$.data.rows[0].date").value("2026-12-05"))
                .andExpect(jsonPath("$.data.rows[0].ratePlanId").value(planIds.get(0)))
                .andExpect(jsonPath("$.data.rows[%d].date".formatted(planIds.size())).value("2026-12-06"))
                .andExpect(jsonPath("$.data.rows[?(@.ratePlanId == %d)].newAmount".formatted(flexId))
                        .value(Matchers.contains(131_000, 131_000)))
                .andExpect(jsonPath("$.data.rows[?(@.ratePlanId == %d)].newAmount".formatted(nrId))
                        .value(Matchers.contains(118_000, 118_000)))
                .andExpect(jsonPath("$.data.skippedPastDates").isEmpty());
    }

    @Test
    @DisplayName("미리보기: 금액이 그대로인 행은 빠진다")
    void preview_sameAmount_excluded() throws Exception {
        preview(body("2026-12-04", "2026-12-05", ALL_DAYS, "[" + flexId + "," + nrId + "]", "SET", "119000", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(2))
                .andExpect(jsonPath("$.data.rows[*].ratePlanId").value(Matchers.contains((int) nrId, (int) nrId)));
    }

    @Test
    @DisplayName("저장: 고른 행만 바꾸고 수정자를 남기며 감사 로그 한 행")
    void apply_updatesRatesAndAudits() throws Exception {
        apply(body("2026-12-02", "2026-12-05", ALL_DAYS, "[" + flexId + "]", "AMOUNT", "-9000", null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updatedCount").value(2))
                .andExpect(jsonPath("$.data.skippedPastDates").value(Matchers.contains("2026-12-02", "2026-12-03")));

        assertThat(amount(flexId, "2026-12-03")).isEqualTo(119_000);
        assertThat(amount(flexId, "2026-12-04")).isEqualTo(110_000);
        assertThat(amount(flexId, "2026-12-05")).isEqualTo(110_000);
        assertThat(amount(nrId, "2026-12-04")).isEqualTo(107_000);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT updated_by FROM daily_rate WHERE room_type_id = ? AND rate_plan_id = ? AND stay_date = '2026-12-04'
                """, Long.class, typeId, flexId)).isEqualTo(adminId);
        assertThat(jdbcTemplate.queryForMap("""
                SELECT action, target_id,
                       jsonb_array_length(before -> 'rates') AS before_count,
                       before -> 'rates' -> 0 ->> 'amount' AS before_amount,
                       after -> 'rates' -> 0 ->> 'amount' AS after_amount,
                       after -> 'rates' -> 1 ->> 'date' AS after_date
                FROM audit_log WHERE target_type = 'DAILY_RATE' AND actor_id = ?
                ORDER BY id DESC LIMIT 1
                """, adminId))
                .containsEntry("action", "UPDATE")
                .containsEntry("target_id", typeId)
                .containsEntry("before_count", 2)
                .containsEntry("before_amount", "119000")
                .containsEntry("after_amount", "110000")
                .containsEntry("after_date", "2026-12-05");
    }

    @Test
    @DisplayName("오류: 0원 이하 S011, 모두 지난 날짜 S012, 요금 없는 날짜 S013, 저장도 같은 검사")
    void bulk_businessErrors() throws Exception {
        preview(body("2026-12-04", "2026-12-05", ALL_DAYS, "[" + nrId + "]", "AMOUNT", "-107000", null))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("S011"))
                .andExpect(jsonPath("$.data.dates").value(Matchers.contains("2026-12-04", "2026-12-05")));
        preview(body("2026-12-02", "2026-12-03", ALL_DAYS, null, "SET", "150000", null))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("S012"));
        apply(body("2026-12-09", "2026-12-12", ALL_DAYS, "[" + flexId + "]", "SET", "150000", null))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("S013"))
                .andExpect(jsonPath("$.data.dates").value(Matchers.contains("2026-12-11", "2026-12-12")));

        assertThat(amount(flexId, "2026-12-09")).isEqualTo(119_000);
    }

    @Test
    @DisplayName("오류: 없는 타입·요금제 404, 요일 없음·값 없음·기간 거꾸로 400")
    void bulk_invalidRequest() throws Exception {
        preview(body("2026-12-04", "2026-12-05", ALL_DAYS, null, "SET", "150000", null)
                .replace("\"roomTypeId\":" + typeId, "\"roomTypeId\":-1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
        preview(body("2026-12-04", "2026-12-05", ALL_DAYS, "[-1]", "SET", "150000", null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
        preview(body("2026-12-04", "2026-12-05", "[]", null, "SET", "150000", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("weekdays"));
        preview(body("2026-12-04", "2026-12-05", ALL_DAYS, null, "SET", null, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("amount"));
        preview(body("2026-12-04", "2026-12-05", ALL_DAYS, null, "PERCENT", null, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("rate"));
        preview(body("2026-12-05", "2026-12-04", ALL_DAYS, null, "SET", "150000", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("to"));
        preview(body("2026-12-04", "2026-12-05", "[\"FUN\"]", null, "SET", "150000", null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"));
    }

    @Test
    @DisplayName("하우스키핑은 403")
    void bulk_housekeeping_forbidden() throws Exception {
        mockMvc.perform(post("/api/rates/bulk").session(data.login("rate-bulk-hk", Role.HOUSEKEEPING))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("2026-12-04", "2026-12-05", ALL_DAYS, null, "SET", "150000", null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }

    private String body(String from, String to, String weekdays, String ratePlanIds, String method, String amount,
            String rate) {
        return """
                {"roomTypeId":%d,"from":"%s","to":"%s","weekdays":%s,"ratePlanIds":%s,"method":"%s","amount":%s,"rate":%s}
                """.formatted(typeId, from, to, weekdays, ratePlanIds, method, amount, rate);
    }

    private ResultActions preview(String body) throws Exception {
        return mockMvc.perform(post("/api/rates/bulk/preview").session(admin)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions apply(String body) throws Exception {
        return mockMvc.perform(post("/api/rates/bulk").session(admin)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long amount(long ratePlanId, String date) {
        return jdbcTemplate.queryForObject(
                "SELECT amount FROM daily_rate WHERE room_type_id = ? AND rate_plan_id = ? AND stay_date = ?::date",
                Long.class, typeId, ratePlanId, date);
    }
}
