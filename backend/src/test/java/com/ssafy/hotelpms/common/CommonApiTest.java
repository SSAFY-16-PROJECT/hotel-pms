package com.ssafy.hotelpms.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.interceptor.AllowRoles;
import com.ssafy.hotelpms.common.response.BaseResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, CommonApiTest.TestController.class})
class CommonApiTest {

    private static final String PASSWORD = "pass1234";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM app_user WHERE login_id IN ('admin', 'hk1', 'retired', 'system')");
        String hash = passwordEncoder.encode(PASSWORD);
        insertUser("admin", hash, "관리자", "ADMIN", true);
        insertUser("hk1", hash, "청소 담당", "HOUSEKEEPING", true);
        insertUser("retired", hash, "퇴사자", "ADMIN", false);
        insertUser("system", null, "시스템", "SYSTEM", true);
    }

    @Test
    void requestWithoutSessionIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A001"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void loginStoresUserInNewSession() throws Exception {
        MockHttpSession oldSession = new MockHttpSession();

        MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/api/auth/login")
                        .session(oldSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("admin", PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.loginId").value("admin"))
                .andExpect(jsonPath("$.data.role").value("ADMIN"))
                .andReturn().getRequest().getSession(false);

        assertThat(oldSession.isInvalid()).isTrue();
        assertThat(session).isNotSameAs(oldSession);
        assertThat(session.getAttribute(LoginUser.SESSION_KEY)).isInstanceOf(LoginUser.class);

        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("관리자"));
    }

    @ParameterizedTest
    @CsvSource({"admin, wrong", "nobody, pass1234", "retired, pass1234", "system, pass1234"})
    void loginFailuresShareOneMessage(String loginId, String password) throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(loginId, password)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("A003"))
                .andExpect(jsonPath("$.message").value("아이디 또는 비밀번호가 올바르지 않습니다."));
    }

    @Test
    void blankLoginReturnsFieldErrors() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("", "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data.length()").value(2));
    }

    @Test
    void logoutEndsSession() throws Exception {
        MockHttpSession session = login("admin");

        mockMvc.perform(post("/api/auth/logout").session(session))
                .andExpect(status().isOk());

        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void housekeepingOnlyReachesAllowedApis() throws Exception {
        MockHttpSession session = login("hk1");

        mockMvc.perform(get("/api/test/admin-only").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("A002"));
        mockMvc.perform(get("/api/test/housekeeping").session(session))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk());
    }

    @Test
    void adminReachesEveryApi() throws Exception {
        MockHttpSession session = login("admin");

        mockMvc.perform(get("/api/test/admin-only").session(session))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/test/housekeeping").session(session))
                .andExpect(status().isOk());
    }

    @Test
    void requestErrorsUseCommonCodes() throws Exception {
        MockHttpSession session = login("admin");

        mockMvc.perform(get("/api/test/items/abc").session(session))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"));
        mockMvc.perform(post("/api/test/echo").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{broken"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"));
        mockMvc.perform(get("/api/test/nothing-here").session(session))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
        mockMvc.perform(post("/api/test/admin-only").session(session))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("C005"));
    }

    private MockHttpSession login(String loginId) throws Exception {
        return (MockHttpSession) mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(loginId, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
    }

    private String loginBody(String loginId, String password) {
        return """
                {"loginId": "%s", "password": "%s"}
                """.formatted(loginId, password);
    }

    private void insertUser(String loginId, String hash, String name, String role, boolean active) {
        jdbcTemplate.update(
                "INSERT INTO app_user (login_id, password_hash, name, role, active) VALUES (?, ?, ?, ?, ?)",
                loginId, hash, name, role, active);
    }

    @RestController
    static class TestController {

        @GetMapping("/api/test/admin-only")
        BaseResponse<Void> adminOnly() {
            return BaseResponse.voidSuccess();
        }

        @AllowRoles(Role.HOUSEKEEPING)
        @GetMapping("/api/test/housekeeping")
        BaseResponse<Void> housekeeping() {
            return BaseResponse.voidSuccess();
        }

        @GetMapping("/api/test/items/{id}")
        BaseResponse<Long> item(@PathVariable long id) {
            return BaseResponse.success(id);
        }

        @PostMapping("/api/test/echo")
        BaseResponse<String> echo(@RequestBody @Valid EchoRequest body) {
            return BaseResponse.success(body.text());
        }
    }

    record EchoRequest(@NotBlank String text) {
    }
}
