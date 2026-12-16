package com.ssafy.hotelpms.operations.guest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import java.util.List;
import java.util.Map;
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
class GuestCommandApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    GuestTestData data;
    MockHttpSession admin;
    long adminId;

    @BeforeEach
    void setUp() {
        data = new GuestTestData(jdbcTemplate);
        data.reset();
        admin = data.login("guest-cmd-admin", Role.ADMIN);
        adminId = jdbcTemplate.queryForObject(
                "SELECT id FROM app_user WHERE login_id = 'guest-cmd-admin'", Long.class);
    }

    @Test
    @DisplayName("수정: 정규화해 저장하고 버전 +1, 바뀐 칸만 가린 값으로 감사 로그")
    void updateGuest_savesNormalizedAndAudits() throws Exception {
        long id = data.insertGuest("김수정", null, null, "kim@mail.example", "+821027100011", null);

        update(id, """
                {"nameKo":"김수정","nameEn":"  kim   sujeong ","nationality":"kr","phone":"010-2710-0099",
                 "email":null,"preferenceMemo":"고층 선호","version":0}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nameEn").value("KIM SUJEONG"))
                .andExpect(jsonPath("$.data.nationality").value("KR"))
                .andExpect(jsonPath("$.data.phone").value("010-****-0099"))
                .andExpect(jsonPath("$.data.email").value("ki***@mail.example"))
                .andExpect(jsonPath("$.data.preferenceMemo").value("고층 선호"))
                .andExpect(jsonPath("$.data.version").value(1));

        assertThat(column(id, "phone")).isEqualTo("+821027100099");
        assertThat(column(id, "email")).isEqualTo("kim@mail.example");
        List<Map<String, Object>> logs = auditLogs(id, "UPDATE");
        assertThat(logs).hasSize(1);
        assertThat(logs.getFirst().get("actor_id")).isEqualTo(adminId);
        assertThat(logs.getFirst().get("before").toString())
                .contains("010-****-0011").doesNotContain("nameKo").doesNotContain("email");
        assertThat(logs.getFirst().get("after").toString())
                .contains("010-****-0099", "KIM SUJEONG", "KR", "고층 선호").doesNotContain("+8210");
    }

    @Test
    @DisplayName("수정: 빈 이메일은 삭제, 실제 이메일로 고치면 임시 이메일 표시가 사라진다")
    void updateGuest_emailClearAndReplace() throws Exception {
        long id = data.insertGuest(null, "MARIA", null, "maria@guest.staylink.test", "+821027100012", null);

        update(id, body("MARIA", "maria@mail.example", 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.otaTempEmail").value(false));
        update(id, body("MARIA", "", 1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value(nullValue()));

        assertThat(column(id, "email")).isNull();
    }

    @Test
    @DisplayName("수정: 바뀐 것이 없으면 감사 로그와 버전 그대로")
    void updateGuest_noChange_noAudit() throws Exception {
        long id = data.insertGuest(null, "SAME NAME", null, null, "+821027100013", null);

        update(id, body("same name", null, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(0));

        assertThat(auditLogs(id, "UPDATE")).isEmpty();
    }

    @Test
    @DisplayName("수정: 이름이 둘 다 비면 400 name")
    void updateGuest_noName_returns400() throws Exception {
        long id = data.insertGuest("김이름", null, null, null, "+821027100014", null);

        update(id, """
                {"nameKo":" ","nameEn":null,"version":0}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[0].field").value("name"))
                .andExpect(jsonPath("$.data[0].message").value("한글 이름과 영문 이름 중 하나 이상 입력하십시오"));
    }

    @Test
    @DisplayName("수정: 이메일 형식, 국적, 숫자 없는 전화번호는 400")
    void updateGuest_invalidFields_returns400() throws Exception {
        long id = data.insertGuest("김형식", null, null, null, "+821027100015", null);

        update(id, """
                {"nameKo":"김형식","email":"not-an-email","version":0}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("email"));
        update(id, """
                {"nameKo":"김형식","nationality":"KOR","version":0}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("nationality"));
        update(id, """
                {"nameKo":"김형식","phone":"없음","version":0}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("phone"));
    }

    @Test
    @DisplayName("수정: 다른 게스트가 쓰는 번호면 422 O008")
    void updateGuest_phoneInUse_returns422() throws Exception {
        data.insertGuest("김기존", null, null, null, "+821027100016", null);
        long id = data.insertGuest("김변경", null, null, null, "+821027100017", null);

        update(id, """
                {"nameKo":"김변경","phone":"010 2710 0016","version":0}
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("O008"))
                .andExpect(jsonPath("$.message").value("이 번호를 쓰는 게스트가 있습니다."));

        assertThat(column(id, "phone")).isEqualTo("+821027100017");
    }

    @Test
    @DisplayName("수정: 버전이 다르면 409, 없으면 404")
    void updateGuest_staleOrMissing() throws Exception {
        long id = data.insertGuest("김버전", null, null, null, "+821027100018", null);

        update(id, body("KIM", null, 3))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("C004"));
        update(99_999_999L, body("KIM", null, 0))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
    }

    @Test
    @DisplayName("전체 보기: 가리지 않은 값과 감사 로그 VIEW_PII")
    void findContact_returnsFullAndAudits() throws Exception {
        long id = data.insertGuest("김연락", null, null, "kim.full@mail.example", "+821027100019", null);

        mockMvc.perform(get("/api/guests/{id}/contact", id).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.guestId").value(id))
                .andExpect(jsonPath("$.data.phone").value("+821027100019"))
                .andExpect(jsonPath("$.data.email").value("kim.full@mail.example"));
        mockMvc.perform(get("/api/guests/{id}/contact", id).session(admin))
                .andExpect(status().isOk());

        List<Map<String, Object>> logs = auditLogs(id, "VIEW_PII");
        assertThat(logs).hasSize(2);
        assertThat(logs.getFirst().get("before")).isNull();
        assertThat(logs.getFirst().get("after")).isNull();
        assertThat(logs.getFirst().get("actor_id")).isEqualTo(adminId);
    }

    @Test
    @DisplayName("하우스키핑 계정 403")
    void housekeeping_forbidden() throws Exception {
        MockHttpSession housekeeper = data.login("guest-cmd-hk", Role.HOUSEKEEPING);
        long id = data.insertGuest("김권한", null, null, null, "+821027100020", null);

        mockMvc.perform(put("/api/guests/{id}", id).session(housekeeper)
                        .contentType(MediaType.APPLICATION_JSON).content(body("KIM", null, 0)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/guests/{id}/contact", id).session(housekeeper))
                .andExpect(status().isForbidden());
        assertThat(auditLogs(id, "VIEW_PII")).isEmpty();
    }

    private ResultActions update(long id, String json) throws Exception {
        return mockMvc.perform(put("/api/guests/{id}", id).session(admin)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String body(String nameEn, String email, int version) {
        String emailJson = email == null ? "null" : "\"" + email + "\"";
        return """
                {"nameKo":null,"nameEn":"%s","email":%s,"version":%d}
                """.formatted(nameEn, emailJson, version);
    }

    private Object column(long id, String column) {
        return jdbcTemplate.queryForObject("SELECT " + column + " FROM guest WHERE id = ?", Object.class, id);
    }

    private List<Map<String, Object>> auditLogs(long guestId, String action) {
        return jdbcTemplate.queryForList("""
                SELECT actor_id, before::text AS before, after::text AS after FROM audit_log
                WHERE target_type = 'GUEST' AND target_id = ? AND action = ? ORDER BY id
                """, guestId, action);
    }
}
