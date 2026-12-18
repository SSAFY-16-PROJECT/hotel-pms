package com.ssafy.hotelpms.sales.inventory;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.sales.roomtype.RoomTypeTestData;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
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

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AvailabilityApiTest {

    private static final String T93 = "$.data.results[?(@.roomTypeCode == 'T93')]";
    private static final String T94 = "$.data.results[?(@.roomTypeCode == 'T94')]";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    RoomTypeTestData data;
    MockHttpSession admin;
    long flexId;
    long nrOffId;
    long nrId;
    long t93;
    long t94;
    long t95;

    @BeforeEach
    void setUp() {
        data = new RoomTypeTestData(jdbcTemplate);
        admin = data.login("availability-admin", Role.ADMIN);
        data.resetBase();
        data.ensureRatePlans();
        deletePlan();
        jdbcTemplate.update("""
                INSERT INTO rate_plan (code, name_ko, name_en, cancel_policy, free_cancel_days, on_sale)
                VALUES ('AVT_NR', '테스트 환불 불가', 'Test NR', 'NON_REFUNDABLE', NULL, true)
                """);
        flexId = data.ratePlanId("RT_FLEX");
        nrOffId = data.ratePlanId("RT_NR");
        nrId = data.ratePlanId("AVT_NR");
        t93 = data.insertRoomType("T93", 93, "0.050", true);
        t94 = data.insertRoomType("T94", 94, "0.050", true);
        t95 = data.insertRoomType("T95", 95, "0.050", false);

        inventory(t93, "2026-12-10", 1, 30, false, 1);
        inventory(t93, "2026-12-11", 0, 35, false, 5);
        inventory(t93, "2026-12-12", 0, 40, false, 1);
        inventory(t94, "2026-12-10", 0, 40, false, 1);
        inventory(t94, "2026-12-11", 0, 0, true, 1);
        inventory(t95, "2026-12-10", 0, 0, false, 1);
        inventory(t95, "2026-12-11", 0, 0, false, 1);
        for (long typeId : new long[] {t93, t94, t95}) {
            rate(typeId, flexId, "2026-12-10", 159_000);
            rate(typeId, flexId, "2026-12-11", 179_000);
            rate(typeId, nrId, "2026-12-10", 140_000);
            rate(typeId, nrId, "2026-12-11", 150_000);
            rate(typeId, nrOffId, "2026-12-10", 130_000);
            rate(typeId, nrOffId, "2026-12-11", 130_000);
        }
    }

    @AfterEach
    void tearDown() {
        data.deleteTestTypes();
        deletePlan();
    }

    @Test
    @DisplayName("가용성: 판매 중인 타입 × 요금제, 타입 순위 → 요금제 순, 박별 요금과 총액, 무료 취소 기한")
    void findAvailability_returnsResults() throws Exception {
        availability("2026-12-10", "2026-12-12", "2", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.checkInDate").value("2026-12-10"))
                .andExpect(jsonPath("$.data.checkOutDate").value("2026-12-12"))
                .andExpect(jsonPath("$.data.nights").value(2))
                .andExpect(jsonPath("$.data.results[?(@.roomTypeCode == 'T95')]").isEmpty())
                .andExpect(jsonPath("$.data.results[?(@.ratePlanId == %d)]".formatted(nrOffId)).isEmpty())
                .andExpect(jsonPath(T93 + ".ratePlanId").value(Matchers.contains((int) flexId, (int) nrId)))
                .andExpect(jsonPath(T93 + ".roomTypeName").value(Matchers.contains("T93 한글", "T93 한글")))
                .andExpect(jsonPath(T93 + ".maxOccupancy").value(Matchers.contains(3, 3)))
                .andExpect(jsonPath(T93 + ".available").value(Matchers.contains(5, 5)))
                .andExpect(jsonPath(T93 + ".bookable").value(Matchers.contains(true, true)))
                .andExpect(jsonPath(T93 + ".unavailableReason").value(Matchers.contains(null, null)))
                .andExpect(jsonPath(T93 + ".ratePlanCode").value(Matchers.contains("RT_FLEX", "AVT_NR")))
                .andExpect(jsonPath(T93 + ".cancelPolicy").value(Matchers.contains("FREE_CANCEL", "NON_REFUNDABLE")))
                .andExpect(jsonPath(T93 + ".freeCancelDays").value(Matchers.contains(3, null)))
                .andExpect(jsonPath(T93 + ".freeCancelDeadline")
                        .value(Matchers.contains("2026-12-07T23:59:00+09:00", null)))
                .andExpect(jsonPath(T93 + ".totalAmount").value(Matchers.contains(338_000, 290_000)))
                .andExpect(jsonPath(T93 + ".firstNightAmount").value(Matchers.contains(159_000, 140_000)))
                .andExpect(jsonPath(T93 + ".nightlyRates[*].stayDate")
                        .value(Matchers.contains("2026-12-10", "2026-12-11", "2026-12-10", "2026-12-11")))
                .andExpect(jsonPath(T94 + ".unavailableReason").value(Matchers.contains("STOP_SELL", "STOP_SELL")))
                .andExpect(jsonPath(T94 + ".unavailableLabel").value(Matchers.contains("판매 중지", "판매 중지")))
                .andExpect(jsonPath(T94 + ".available").value(Matchers.contains(0, 0)));
    }

    @Test
    @DisplayName("가용성: 인원 초과, 도착일 최소 숙박, 판매 불가")
    void findAvailability_unavailableReasons() throws Exception {
        availability("2026-12-10", "2026-12-12", "3", "1")
                .andExpect(jsonPath(T93 + ".unavailableReason")
                        .value(Matchers.contains("OCCUPANCY_EXCEEDED", "OCCUPANCY_EXCEEDED")))
                .andExpect(jsonPath(T93 + ".unavailableLabel").value(Matchers.contains("인원 초과", "인원 초과")));
        availability("2026-12-11", "2026-12-12", "1", null)
                .andExpect(jsonPath(T93 + ".unavailableReason").value(Matchers.contains("MIN_STAY", "MIN_STAY")))
                .andExpect(jsonPath(T93 + ".unavailableLabel").value(Matchers.contains("최소 5박", "최소 5박")))
                .andExpect(jsonPath(T93 + ".bookable").value(Matchers.contains(false, false)));
        availability("2026-12-10", "2026-12-11", "1", null)
                .andExpect(jsonPath(T94 + ".unavailableReason").value(Matchers.contains("SOLD_OUT", "SOLD_OUT")))
                .andExpect(jsonPath(T94 + ".unavailableLabel").value(Matchers.contains("판매 불가", "판매 불가")))
                .andExpect(jsonPath(T93 + ".available").value(Matchers.contains(9, 9)));
    }

    @Test
    @DisplayName("가용성: 요금 행이나 재고 행이 없는 날이 끼면 그 행은 결과에서 빠진다")
    void findAvailability_missingRows_excluded() throws Exception {
        availability("2026-12-11", "2026-12-13", "1", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath(T93).isEmpty());
        availability("2026-12-11", "2026-12-13", "1", null)
                .andExpect(jsonPath(T94).isEmpty());
    }

    @Test
    @DisplayName("가용성: 영업일 이전, 체크아웃이 체크인 이전, 성인 0명은 필드 오류, 쿼리 빠지면 400")
    void findAvailability_invalidQuery() throws Exception {
        availability("2026-12-03", "2026-12-03", "0", "-1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[*].field")
                        .value(Matchers.contains("checkInDate", "checkOutDate", "adults", "children")))
                .andExpect(jsonPath("$.data[0].message").value("영업일 이전 날짜는 고를 수 없습니다"))
                .andExpect(jsonPath("$.data[2].message").value("성인은 1명 이상이어야 합니다"));
        mockMvc.perform(get("/api/availability").session(admin)
                        .param("checkInDate", "2026-12-10").param("checkOutDate", "2026-12-11"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"));
    }

    @Test
    @DisplayName("가용성: 하우스키핑은 403")
    void findAvailability_housekeeping_forbidden() throws Exception {
        mockMvc.perform(get("/api/availability").session(data.login("availability-hk", Role.HOUSEKEEPING))
                        .param("checkInDate", "2026-12-10").param("checkOutDate", "2026-12-11")
                        .param("adults", "1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }

    private ResultActions availability(String checkIn, String checkOut, String adults, String children)
            throws Exception {
        var request = get("/api/availability").session(admin)
                .param("checkInDate", checkIn).param("checkOutDate", checkOut).param("adults", adults);
        if (children != null) {
            request.param("children", children);
        }
        return mockMvc.perform(request);
    }

    private void inventory(long typeId, String date, int outOfOrder, int sold, boolean stopSell, int minStay) {
        jdbcTemplate.update("""
                INSERT INTO inventory (room_type_id, stay_date, room_count, out_of_order_count, sold_count,
                                       stop_sell, min_stay)
                VALUES (?, ?::date, 40, ?, ?, ?, ?)
                """, typeId, date, outOfOrder, sold, stopSell, minStay);
    }

    private void rate(long typeId, long ratePlanId, String date, long amount) {
        jdbcTemplate.update("INSERT INTO daily_rate (room_type_id, rate_plan_id, stay_date, amount) VALUES (?, ?, ?::date, ?)",
                typeId, ratePlanId, date, amount);
    }

    private void deletePlan() {
        jdbcTemplate.update("DELETE FROM daily_rate WHERE rate_plan_id IN (SELECT id FROM rate_plan WHERE code = 'AVT_NR')");
        jdbcTemplate.update("DELETE FROM rate_plan WHERE code = 'AVT_NR'");
    }
}
