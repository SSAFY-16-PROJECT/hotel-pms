package com.ssafy.hotelpms.sales.roomtype;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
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
class RoomTypeCommandApiTest {

    private static final long FLEX_AMOUNT = 120_000L;
    private static final long NR_AMOUNT = 108_000L;
    private static final long OTHER_AMOUNT = 50_000L;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    RoomTypeRepository roomTypeRepository;

    RoomTypeTestData data;
    MockHttpSession admin;
    long adminId;

    @BeforeEach
    void setUp() {
        data = new RoomTypeTestData(jdbcTemplate);
        admin = data.login("room-type-cmd-admin", Role.ADMIN);
        adminId = data.userId("room-type-cmd-admin");
        data.resetBase();
        data.ensureRatePlans();
    }

    @AfterEach
    void tearDown() {
        data.deleteTestTypes();
    }

    @Test
    @DisplayName("등록: 타입 저장, 영업일부터 365일 빈 재고, 요금제마다 기본 금액 요금, 감사 로그 CREATE")
    void createRoomType_savesTypeInventoryAndRates() throws Exception {
        create(body("T90", 90, 2, 3, "0.050", true, baseRates()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("T90"))
                .andExpect(jsonPath("$.data.nameKo").value("테스트 타입"))
                .andExpect(jsonPath("$.data.nameEn").value("Test Type"))
                .andExpect(jsonPath("$.data.rank").value(90))
                .andExpect(jsonPath("$.data.baseOccupancy").value(2))
                .andExpect(jsonPath("$.data.maxOccupancy").value(3))
                .andExpect(jsonPath("$.data.description").value("싱글 침대 2"))
                .andExpect(jsonPath("$.data.overbookRate").value(0.05))
                .andExpect(jsonPath("$.data.onSale").value(true))
                .andExpect(jsonPath("$.data.roomCount").value(0))
                .andExpect(jsonPath("$.data.overbookAllowance").value(0))
                .andExpect(jsonPath("$.data.version").value(0));

        long typeId = data.roomTypeId("T90");
        Map<String, Object> inventory = jdbcTemplate.queryForMap("""
                SELECT count(*) AS days, min(stay_date)::text AS first_date, max(stay_date)::text AS last_date,
                       bool_and(room_count = 0 AND out_of_order_count = 0 AND sold_count = 0
                                AND NOT stop_sell AND min_stay = 1) AS empty
                FROM inventory WHERE room_type_id = ?
                """, typeId);
        assertThat(inventory).containsEntry("days", 365L)
                .containsEntry("first_date", "2026-12-04")
                .containsEntry("last_date", "2027-12-03")
                .containsEntry("empty", true);

        Map<Long, Long> ratesPerPlan = jdbcTemplate.queryForList("""
                        SELECT rate_plan_id, count(*) AS days, min(amount) AS min_amount, max(amount) AS max_amount,
                               min(stay_date)::text AS first_date, max(stay_date)::text AS last_date
                        FROM daily_rate WHERE room_type_id = ? GROUP BY rate_plan_id
                        """, typeId).stream()
                .peek(row -> assertThat(row).containsEntry("days", 365L)
                        .containsEntry("first_date", "2026-12-04")
                        .containsEntry("last_date", "2027-12-03")
                        .containsEntry("min_amount", row.get("max_amount")))
                .collect(Collectors.toMap(row -> (Long) row.get("rate_plan_id"), row -> (Long) row.get("min_amount")));
        assertThat(ratesPerPlan).containsOnlyKeys(data.ratePlanIds())
                .containsEntry(data.ratePlanId("RT_FLEX"), FLEX_AMOUNT)
                .containsEntry(data.ratePlanId("RT_NR"), NR_AMOUNT);

        Map<String, Object> audit = lastAudit();
        assertThat(audit).containsEntry("action", "CREATE")
                .containsEntry("target_id", typeId)
                .containsEntry("after_code", "T90")
                .containsEntry("after_nr_amount", String.valueOf(NR_AMOUNT));
    }

    @Test
    @DisplayName("등록: 빈 설명은 null, 판매 중단으로도 만들 수 있음")
    void createRoomType_blankDescriptionAndClosed() throws Exception {
        create(body("T90", 90, 2, 2, "0", false, baseRates()).replace("싱글 침대 2", "  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.description").doesNotExist())
                .andExpect(jsonPath("$.data.onSale").value(false));
    }

    @Test
    @DisplayName("등록: 입력 오류는 400 필드 오류, 아무것도 만들지 않음")
    void createRoomType_invalidInput_returnsFieldError() throws Exception {
        expectFieldError(create(body("T90", 90, 3, 2, "0.050", true, baseRates())),
                "maxOccupancy", "최대 인원은 기준 인원보다 작을 수 없습니다");
        expectFieldError(create(body("T90", 90, 2, 3, "0.050", true, "[]")),
                "baseRates", "요금제마다 0보다 큰 기본 요금을 하나씩 입력하십시오");
        expectFieldError(create(body("T90", 90, 2, 3, "0.050", true,
                        baseRates().replace(String.valueOf(NR_AMOUNT), "0"))),
                "baseRates", "요금제마다 0보다 큰 기본 요금을 하나씩 입력하십시오");
        expectFieldError(create(body("t90", 90, 2, 3, "0.050", true, baseRates())),
                "code", "코드는 영문 대문자와 숫자 10자 이내로 입력하십시오");
        expectFieldError(create(body("T90", 0, 2, 3, "0.050", true, baseRates())),
                "rank", "순위는 1 이상이어야 합니다");
        expectFieldError(create(body("T90", 90, 2, 3, "1", true, baseRates())),
                "overbookRate", "오버부킹 허용률은 0 이상 1 미만이어야 합니다");
        expectFieldError(create(body("T90", 90, 2, 3, "0.0505", true, baseRates())),
                "overbookRate", "오버부킹 허용률은 소수 셋째 자리까지 입력하십시오");

        assertThat(testTypeCount()).isZero();
    }

    @Test
    @DisplayName("등록: 같은 코드는 422 S009, 같은 순위는 422 S010, 재고와 요금을 만들지 않음")
    void createRoomType_duplicate_returnsRuleError() throws Exception {
        data.insertRoomType("T90", 90, "0.050", true);

        expectRule(create(body("T90", 91, 2, 3, "0.050", true, baseRates())), "S009", "이미 쓰는 코드입니다");
        expectRule(create(body("T91", 90, 2, 3, "0.050", true, baseRates())), "S010", "이미 쓰는 순위입니다");

        assertThat(testTypeCount()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM inventory WHERE room_type_id IN " + RoomTypeTestData.TEST_TYPES, Long.class))
                .isZero();
    }

    @Test
    @DisplayName("등록: 확인 뒤 같은 코드가 먼저 저장돼도 DB 제약을 422 S009로")
    void createRoomType_concurrentDuplicate_returnsRuleError() throws Exception {
        data.insertRoomType("T90", 90, "0.050", true);
        doReturn(false).when(roomTypeRepository).existsByCode(anyString());

        expectRule(create(body("T90", 91, 2, 3, "0.050", true, baseRates())), "S009", "이미 쓰는 코드입니다");
        assertThat(testTypeCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("등록: 하우스키핑은 403")
    void createRoomType_housekeeping_forbidden() throws Exception {
        MockHttpSession housekeeper = data.login("room-type-cmd-hk", Role.HOUSEKEEPING);

        mockMvc.perform(post("/api/room-types").session(housekeeper)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("T90", 90, 2, 3, "0.050", true, baseRates())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
        assertThat(testTypeCount()).isZero();
    }

    private ResultActions create(String body) throws Exception {
        return mockMvc.perform(post("/api/room-types").session(admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private String baseRates() {
        long flexId = data.ratePlanId("RT_FLEX");
        long nrId = data.ratePlanId("RT_NR");
        return data.ratePlanIds().stream()
                .map(id -> "{\"ratePlanId\":%d,\"amount\":%d}".formatted(id,
                        id == flexId ? FLEX_AMOUNT : id == nrId ? NR_AMOUNT : OTHER_AMOUNT))
                .collect(Collectors.joining(",", "[", "]"));
    }

    private static String body(String code, int rank, int baseOccupancy, int maxOccupancy, String overbookRate,
            boolean onSale, String baseRates) {
        return """
                {"code":"%s","nameKo":" 테스트 타입 ","nameEn":"Test Type","rank":%d,
                 "baseOccupancy":%d,"maxOccupancy":%d,"description":"싱글 침대 2",
                 "overbookRate":%s,"onSale":%b,"baseRates":%s}
                """.formatted(code, rank, baseOccupancy, maxOccupancy, overbookRate, onSale, baseRates);
    }

    private long testTypeCount() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM room_type WHERE rank >= 90", Long.class);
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
                       after -> 'baseRates' ->> ? AS after_nr_amount
                FROM audit_log WHERE target_type = 'ROOM_TYPE' AND actor_id = ?
                ORDER BY id DESC LIMIT 1
                """, String.valueOf(data.ratePlanId("RT_NR")), adminId);
    }
}
