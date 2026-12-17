package com.ssafy.hotelpms.sales.rate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.sales.rate.repository.RatePlanRepository;
import com.ssafy.hotelpms.sales.roomtype.RoomTypeTestData;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RatePlanCommandApiTest {

    private static final String TEST_PLANS = "(SELECT id FROM rate_plan WHERE code LIKE 'RPT%')";
    private static final long TEST_TYPE_AMOUNT = 77_000L;
    private static final long OTHER_AMOUNT = 50_000L;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    RatePlanRepository ratePlanRepository;

    RoomTypeTestData data;
    MockHttpSession admin;
    long adminId;
    long testTypeId;

    @BeforeEach
    void setUp() {
        data = new RoomTypeTestData(jdbcTemplate);
        admin = data.login("rate-plan-cmd-admin", Role.ADMIN);
        adminId = data.userId("rate-plan-cmd-admin");
        deleteTestPlans();
        data.resetBase();
        testTypeId = data.insertRoomType("T90", 90, "0.050", true);
        data.setRoomCount(testTypeId, "2026-12-03", 5);
        data.setRoomCount(testTypeId, RoomTypeTestData.BUSINESS_DATE, 5);
        data.setRoomCount(testTypeId, "2026-12-05", 5);
    }

    @AfterEach
    void tearDown() {
        deleteTestPlans();
        data.deleteTestTypes();
    }

    @Test
    @DisplayName("등록: 요금제 저장, 타입마다 영업일 이후 재고 날짜에 기본 금액 요금, 감사 로그 CREATE")
    void createRatePlan_savesPlanAndRates() throws Exception {
        create(body("RPT1", "FREE_CANCEL", "7", true, baseRates()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("RPT1"))
                .andExpect(jsonPath("$.data.nameKo").value("얼리버드"))
                .andExpect(jsonPath("$.data.nameEn").value("Early Bird"))
                .andExpect(jsonPath("$.data.cancelPolicy").value("FREE_CANCEL"))
                .andExpect(jsonPath("$.data.freeCancelDays").value(7))
                .andExpect(jsonPath("$.data.onSale").value(true));

        long planId = planId("RPT1");
        assertThat(jdbcTemplate.queryForList(
                "SELECT stay_date::text FROM daily_rate WHERE rate_plan_id = ? AND room_type_id = ? ORDER BY stay_date",
                String.class, planId, testTypeId))
                .containsExactly("2026-12-04", "2026-12-05");
        assertThat(jdbcTemplate.queryForList(
                "SELECT DISTINCT amount FROM daily_rate WHERE rate_plan_id = ? AND room_type_id = ?",
                Long.class, planId, testTypeId))
                .containsExactly(TEST_TYPE_AMOUNT);
        Map<Long, Long> expectedDays = jdbcTemplate.queryForList("""
                        SELECT t.id, count(i.stay_date) AS days
                        FROM room_type t LEFT JOIN inventory i ON i.room_type_id = t.id AND i.stay_date >= DATE '2026-12-04'
                        GROUP BY t.id
                        """).stream()
                .collect(Collectors.toMap(row -> (Long) row.get("id"), row -> (Long) row.get("days")));
        Map<Long, Long> createdDays = jdbcTemplate.queryForList("""
                        SELECT t.id, count(r.stay_date) AS days
                        FROM room_type t LEFT JOIN daily_rate r ON r.room_type_id = t.id AND r.rate_plan_id = ?
                        GROUP BY t.id
                        """, planId).stream()
                .collect(Collectors.toMap(row -> (Long) row.get("id"), row -> (Long) row.get("days")));
        assertThat(createdDays).isEqualTo(expectedDays);

        assertThat(lastAudit()).containsEntry("action", "CREATE")
                .containsEntry("target_id", planId)
                .containsEntry("after_code", "RPT1")
                .containsEntry("after_type_amount", String.valueOf(TEST_TYPE_AMOUNT));
    }

    @Test
    @DisplayName("등록: 환불 불가는 기한 없이, 판매 중단으로도 만들 수 있음")
    void createRatePlan_nonRefundableClosed() throws Exception {
        create(body("RPT1", "NON_REFUNDABLE", "null", false, baseRates()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cancelPolicy").value("NON_REFUNDABLE"))
                .andExpect(jsonPath("$.data.freeCancelDays").doesNotExist())
                .andExpect(jsonPath("$.data.onSale").value(false));
    }

    @Test
    @DisplayName("등록: 입력 오류는 400 필드 오류, 아무것도 만들지 않음")
    void createRatePlan_invalidInput_returnsFieldError() throws Exception {
        expectFieldError(create(body("RPT1", "FREE_CANCEL", "null", true, baseRates())),
                "freeCancelDays", "무료 취소 기한을 입력하십시오");
        expectFieldError(create(body("RPT1", "NON_REFUNDABLE", "3", true, baseRates())),
                "freeCancelDays", "환불 불가 요금제는 무료 취소 기한을 비워 두십시오");
        expectFieldError(create(body("RPT1", "FREE_CANCEL", "-1", true, baseRates())),
                "freeCancelDays", "무료 취소 기한은 0 이상이어야 합니다");
        expectFieldError(create(body("rpt1", "FREE_CANCEL", "3", true, baseRates())),
                "code", "코드는 영문 대문자와 숫자 20자 이내로 입력하십시오");
        expectFieldError(create(body("RPT1", "FREE_CANCEL", "3", true, "[]")),
                "baseRates", "객실 타입마다 0보다 큰 기본 요금을 하나씩 입력하십시오");
        expectFieldError(create(body("RPT1", "FREE_CANCEL", "3", true,
                        baseRates().replace(String.valueOf(TEST_TYPE_AMOUNT), "0"))),
                "baseRates", "객실 타입마다 0보다 큰 기본 요금을 하나씩 입력하십시오");
        create(body("RPT1", "SOMETIMES", "3", true, baseRates()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"));

        assertThat(testPlanCount()).isZero();
    }

    @Test
    @DisplayName("등록: 같은 코드는 422 S009, 요금을 만들지 않음")
    void createRatePlan_duplicateCode_returnsRuleError() throws Exception {
        create(body("RPT1", "FREE_CANCEL", "3", true, baseRates())).andExpect(status().isOk());
        long rates = testRateCount();

        expectRule(create(body("RPT1", "NON_REFUNDABLE", "null", true, baseRates())), "S009", "이미 쓰는 코드입니다");

        assertThat(testPlanCount()).isEqualTo(1);
        assertThat(testRateCount()).isEqualTo(rates);
    }

    @Test
    @DisplayName("등록: 확인 뒤 같은 코드가 먼저 저장돼도 DB 제약을 422 S009로")
    void createRatePlan_concurrentDuplicate_returnsRuleError() throws Exception {
        create(body("RPT1", "FREE_CANCEL", "3", true, baseRates())).andExpect(status().isOk());
        doReturn(false).when(ratePlanRepository).existsByCode(anyString());

        expectRule(create(body("RPT1", "FREE_CANCEL", "3", true, baseRates())), "S009", "이미 쓰는 코드입니다");
        assertThat(testPlanCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("등록: 하우스키핑은 403")
    void createRatePlan_housekeeping_forbidden() throws Exception {
        MockHttpSession housekeeper = data.login("rate-plan-cmd-hk", Role.HOUSEKEEPING);

        mockMvc.perform(post("/api/rate-plans").session(housekeeper)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("RPT1", "FREE_CANCEL", "3", true, baseRates())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
        assertThat(testPlanCount()).isZero();
    }

    @Test
    @DisplayName("수정: 이름, 취소 정책, 판매 저장, 코드와 요금은 그대로, 바뀐 칸만 감사 로그")
    void updateRatePlan_savesChangesAndRecordsChangedFields() throws Exception {
        create(body("RPT1", "FREE_CANCEL", "3", true, baseRates())).andExpect(status().isOk());
        long planId = planId("RPT1");
        long rates = testRateCount();

        update(planId, updateBody(" 새 이름 ", "NON_REFUNDABLE", "null", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(planId))
                .andExpect(jsonPath("$.data.code").value("RPT1"))
                .andExpect(jsonPath("$.data.nameKo").value("새 이름"))
                .andExpect(jsonPath("$.data.nameEn").value("Early Bird"))
                .andExpect(jsonPath("$.data.cancelPolicy").value("NON_REFUNDABLE"))
                .andExpect(jsonPath("$.data.freeCancelDays").doesNotExist())
                .andExpect(jsonPath("$.data.onSale").value(false));

        assertThat(planId("RPT1")).isEqualTo(planId);
        assertThat(testRateCount()).isEqualTo(rates);
        assertThat(jdbcTemplate.queryForMap("""
                SELECT action, target_id, after ->> 'nameKo' AS after_name_ko,
                       (SELECT string_agg(k, ',' ORDER BY k) FROM jsonb_object_keys(before) k) AS before_keys
                FROM audit_log WHERE target_type = 'RATE_PLAN' AND actor_id = ?
                ORDER BY id DESC LIMIT 1
                """, adminId))
                .containsEntry("action", "UPDATE")
                .containsEntry("target_id", planId)
                .containsEntry("before_keys", "cancelPolicy,freeCancelDays,nameKo,onSale")
                .containsEntry("after_name_ko", "새 이름");
    }

    @Test
    @DisplayName("수정: 값이 같으면 감사 로그를 남기지 않음")
    void updateRatePlan_sameValues_noAudit() throws Exception {
        create(body("RPT1", "FREE_CANCEL", "3", true, baseRates())).andExpect(status().isOk());
        long planId = planId("RPT1");
        long lastAuditId = lastAuditId();

        update(planId, updateBody("얼리버드", "FREE_CANCEL", "3", true)).andExpect(status().isOk());

        assertThat(lastAuditId()).isEqualTo(lastAuditId);
    }

    @Test
    @DisplayName("수정: 없는 id 404, 입력 오류 400. 저장하지 않음")
    void updateRatePlan_rejected_keepsPlan() throws Exception {
        create(body("RPT1", "FREE_CANCEL", "3", true, baseRates())).andExpect(status().isOk());
        long planId = planId("RPT1");

        update(999_999L, updateBody("새 이름", "FREE_CANCEL", "3", true))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
        expectFieldError(update(planId, updateBody("새 이름", "FREE_CANCEL", "null", true)),
                "freeCancelDays", "무료 취소 기한을 입력하십시오");
        expectFieldError(update(planId, updateBody("새 이름", "NON_REFUNDABLE", "3", true)),
                "freeCancelDays", "환불 불가 요금제는 무료 취소 기한을 비워 두십시오");
        expectFieldError(update(planId, updateBody(" ", "FREE_CANCEL", "3", true)),
                "nameKo", "한글 이름을 입력하십시오");

        assertThat(jdbcTemplate.queryForMap(
                "SELECT name_ko, cancel_policy, free_cancel_days FROM rate_plan WHERE id = ?", planId))
                .containsEntry("name_ko", "얼리버드")
                .containsEntry("cancel_policy", "FREE_CANCEL")
                .containsEntry("free_cancel_days", 3);
    }

    @Test
    @DisplayName("수정: 하우스키핑은 403")
    void updateRatePlan_housekeeping_forbidden() throws Exception {
        create(body("RPT1", "FREE_CANCEL", "3", true, baseRates())).andExpect(status().isOk());
        MockHttpSession housekeeper = data.login("rate-plan-cmd-hk", Role.HOUSEKEEPING);

        mockMvc.perform(put("/api/rate-plans/{id}", planId("RPT1")).session(housekeeper)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody("새 이름", "FREE_CANCEL", "3", true)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }

    private ResultActions update(long id, String body) throws Exception {
        return mockMvc.perform(put("/api/rate-plans/{id}", id).session(admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private static String updateBody(String nameKo, String cancelPolicy, String freeCancelDays, boolean onSale) {
        return """
                {"code":"X99","nameKo":"%s","nameEn":"Early Bird","cancelPolicy":"%s",
                 "freeCancelDays":%s,"onSale":%b}
                """.formatted(nameKo, cancelPolicy, freeCancelDays, onSale);
    }

    private long lastAuditId() {
        return jdbcTemplate.queryForObject("SELECT coalesce(max(id), 0) FROM audit_log", Long.class);
    }

    private ResultActions create(String body) throws Exception {
        return mockMvc.perform(post("/api/rate-plans").session(admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private static String body(String code, String cancelPolicy, String freeCancelDays, boolean onSale,
            String baseRates) {
        return """
                {"code":"%s","nameKo":" 얼리버드 ","nameEn":"Early Bird","cancelPolicy":"%s",
                 "freeCancelDays":%s,"onSale":%b,"baseRates":%s}
                """.formatted(code, cancelPolicy, freeCancelDays, onSale, baseRates);
    }

    private String baseRates() {
        List<Long> typeIds = jdbcTemplate.queryForList("SELECT id FROM room_type ORDER BY id", Long.class);
        return typeIds.stream()
                .map(id -> "{\"roomTypeId\":%d,\"amount\":%d}".formatted(id,
                        id == testTypeId ? TEST_TYPE_AMOUNT : OTHER_AMOUNT))
                .collect(Collectors.joining(",", "[", "]"));
    }

    private long planId(String code) {
        return jdbcTemplate.queryForObject("SELECT id FROM rate_plan WHERE code = ?", Long.class, code);
    }

    private long testPlanCount() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM rate_plan WHERE code LIKE 'RPT%'", Long.class);
    }

    private long testRateCount() {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM daily_rate WHERE rate_plan_id IN " + TEST_PLANS, Long.class);
    }

    private void deleteTestPlans() {
        jdbcTemplate.update("DELETE FROM daily_rate WHERE rate_plan_id IN " + TEST_PLANS);
        jdbcTemplate.update("DELETE FROM rate_plan WHERE code LIKE 'RPT%'");
    }

    private void expectFieldError(ResultActions result, String field, String message) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].field").value(field))
                .andExpect(jsonPath("$.data[0].message").value(message));
    }

    private void expectRule(ResultActions result, String code, String message) throws Exception {
        result.andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.message").value(message));
    }

    private Map<String, Object> lastAudit() {
        return jdbcTemplate.queryForMap("""
                SELECT action, target_id, after ->> 'code' AS after_code,
                       after -> 'baseRates' ->> ? AS after_type_amount
                FROM audit_log WHERE target_type = 'RATE_PLAN' AND actor_id = ?
                ORDER BY id DESC LIMIT 1
                """, String.valueOf(testTypeId), adminId);
    }
}
