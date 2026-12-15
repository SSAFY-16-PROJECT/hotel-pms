package com.ssafy.hotelpms.sales.rate;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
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

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RatePlanApiTest {

    private static final String TEST_PLANS = "(SELECT id FROM rate_plan WHERE code LIKE 'RP_TEST_%')";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        deleteTestPlans();
    }

    @AfterEach
    void tearDown() {
        deleteTestPlans();
    }

    @Test
    @DisplayName("목록: id 순, 판매 중단 요금제 포함, 환불 불가는 기한 null")
    void findRatePlans_sortedById() throws Exception {
        jdbcTemplate.update("""
                INSERT INTO rate_plan (code, name_ko, name_en, cancel_policy, free_cancel_days, on_sale)
                VALUES ('RP_TEST_FLEX', '무료 취소', 'Flexible', 'FREE_CANCEL', 3, true),
                       ('RP_TEST_NR', '환불 불가', 'Non-refundable', 'NON_REFUNDABLE', NULL, false)
                """);

        mockMvc.perform(get("/api/rate-plans").session(login("rate-plan-admin", Role.ADMIN)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.code =~ /RP_TEST_.*/)].code").value(contains("RP_TEST_FLEX", "RP_TEST_NR")))
                .andExpect(jsonPath("$.data[?(@.code == 'RP_TEST_FLEX')].nameKo").value(contains("무료 취소")))
                .andExpect(jsonPath("$.data[?(@.code == 'RP_TEST_FLEX')].nameEn").value(contains("Flexible")))
                .andExpect(jsonPath("$.data[?(@.code == 'RP_TEST_FLEX')].cancelPolicy").value(contains("FREE_CANCEL")))
                .andExpect(jsonPath("$.data[?(@.code == 'RP_TEST_FLEX')].freeCancelDays").value(contains(3)))
                .andExpect(jsonPath("$.data[?(@.code == 'RP_TEST_FLEX')].onSale").value(contains(true)))
                .andExpect(jsonPath("$.data[?(@.code == 'RP_TEST_NR')].cancelPolicy").value(contains("NON_REFUNDABLE")))
                .andExpect(jsonPath("$.data[?(@.code == 'RP_TEST_NR')].freeCancelDays").value(contains((Object) null)))
                .andExpect(jsonPath("$.data[?(@.code == 'RP_TEST_NR')].onSale").value(contains(false)));
    }

    @Test
    @DisplayName("목록: 하우스키핑은 403")
    void findRatePlans_housekeeping_forbidden() throws Exception {
        mockMvc.perform(get("/api/rate-plans").session(login("rate-plan-hk", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
    }

    private void deleteTestPlans() {
        jdbcTemplate.update("DELETE FROM daily_rate WHERE rate_plan_id IN " + TEST_PLANS);
        jdbcTemplate.update("DELETE FROM rate_plan WHERE code LIKE 'RP_TEST_%'");
    }

    private MockHttpSession login(String loginId, Role role) {
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES (?, 'unused', ?, ?, true) ON CONFLICT (login_id) DO NOTHING
                """, loginId, loginId, role.name());
        long id = jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = ?", Long.class, loginId);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(id, loginId, loginId, role));
        return session;
    }
}
