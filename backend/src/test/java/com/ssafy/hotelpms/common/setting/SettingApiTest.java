package com.ssafy.hotelpms.common.setting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SettingApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    MockHttpSession admin;
    MockHttpSession housekeeper;
    long adminId;

    @BeforeEach
    void setUp() {
        adminId = ensureUser("setting-admin", "설정 관리자", Role.ADMIN);
        long housekeeperId = ensureUser("setting-hk", "설정 청소", Role.HOUSEKEEPING);
        admin = sessionOf(new LoginUser(adminId, "setting-admin", "설정 관리자", Role.ADMIN));
        housekeeper = sessionOf(new LoginUser(housekeeperId, "setting-hk", "설정 청소", Role.HOUSEKEEPING));

        jdbcTemplate.update("""
                INSERT INTO hotel_setting (id, hotel_code, name, current_business_date,
                                           check_in_time, check_out_time, night_audit_time, version)
                VALUES (1, 'HSD', '호텔 싸피', DATE '2026-12-04', '15:00', '11:00', '02:00', 0)
                ON CONFLICT (id) DO UPDATE SET name = '호텔 싸피', current_business_date = DATE '2026-12-04',
                    check_in_time = '15:00', check_out_time = '11:00', night_audit_time = '02:00',
                    version = 0, updated_at = NULL
                """);
    }

    @Test
    void getReturnsHotelSetting() throws Exception {
        mockMvc.perform(get("/api/settings/hotel").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("호텔 싸피"))
                .andExpect(jsonPath("$.data.currentBusinessDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.checkInTime").value("15:00"))
                .andExpect(jsonPath("$.data.version").value(0));
    }

    @Test
    void updateSavesAndRecordsAuditLog() throws Exception {
        mockMvc.perform(put("/api/settings/hotel").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("호텔 싸피 대전", "14:00", "11:30", "02:30", 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("호텔 싸피 대전"))
                .andExpect(jsonPath("$.data.checkInTime").value("14:00"))
                .andExpect(jsonPath("$.data.version").value(1));

        Map<String, Object> audit = jdbcTemplate.queryForMap("""
                SELECT action, before ->> 'name' AS before_name, after ->> 'checkOutTime' AS after_check_out
                FROM audit_log WHERE target_type = 'HOTEL_SETTING' AND actor_id = ?
                ORDER BY id DESC LIMIT 1
                """, adminId);
        assertThat(audit.get("action")).isEqualTo("UPDATE");
        assertThat(audit.get("before_name")).isEqualTo("호텔 싸피");
        assertThat(audit.get("after_check_out")).isEqualTo("11:30");
    }

    @Test
    void updateWithOldVersionIsConflict() throws Exception {
        mockMvc.perform(put("/api/settings/hotel").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("호텔 싸피", "15:00", "11:00", "02:00", 3)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("C004"));
    }

    @Test
    void checkOutNotBeforeCheckInIsInvalid() throws Exception {
        mockMvc.perform(put("/api/settings/hotel").session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("호텔 싸피", "11:00", "11:00", "02:00", 0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("checkOutBeforeCheckIn"))
                .andExpect(jsonPath("$.data[0].message").value("체크아웃 시각은 체크인 시각보다 빨라야 합니다"));
    }

    @Test
    void housekeepingCannotUseSettings() throws Exception {
        mockMvc.perform(get("/api/settings/hotel").session(housekeeper))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/users").session(housekeeper))
                .andExpect(status().isForbidden());
    }

    @Test
    void usersAreListedByRole() throws Exception {
        String json = mockMvc.perform(get("/api/users").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.loginId == 'setting-admin')].active").value(true))
                .andReturn().getResponse().getContentAsString();

        List<String> roles = JsonPath.read(json, "$.data[*].role");
        List<Integer> order = roles.stream().map(role -> Role.valueOf(role).ordinal()).toList();
        assertThat(order).isSorted();
    }

    private long ensureUser(String loginId, String name, Role role) {
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES (?, 'unused', ?, ?, true) ON CONFLICT (login_id) DO NOTHING
                """, loginId, name, role.name());
        return jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = ?", Long.class, loginId);
    }

    private MockHttpSession sessionOf(LoginUser user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, user);
        return session;
    }

    private String body(String name, String checkIn, String checkOut, String nightAudit, int version) {
        return """
                {"name":"%s","checkInTime":"%s","checkOutTime":"%s","nightAuditTime":"%s","version":%d}
                """.formatted(name, checkIn, checkOut, nightAudit, version);
    }
}
