package com.ssafy.hotelpms.ai.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.ai.assistant.listener.AssistantSessionListener;
import com.ssafy.hotelpms.ai.assistant.service.AssistantHistoryService;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import jakarta.servlet.http.HttpSessionEvent;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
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
class AssistantHistoryApiTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-04");
    private static final String YESTERDAY = "2026-12-03";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    AssistantHistoryService assistantHistoryService;

    @Autowired
    AssistantSessionListener sessionListener;

    long adminId;
    long otherId;
    MockHttpSession admin;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("""
                INSERT INTO hotel_setting (id, hotel_code, name, current_business_date,
                                           check_in_time, check_out_time, night_audit_time, version)
                VALUES (1, 'HSD', '호텔 싸피', DATE '2026-12-04', '15:00', '11:00', '02:00', 0)
                ON CONFLICT (id) DO UPDATE SET current_business_date = DATE '2026-12-04'
                """);
        jdbcTemplate.update("DELETE FROM spring_ai_chat_memory");
        adminId = user("asst-admin", Role.ADMIN);
        otherId = user("asst-other", Role.ADMIN);
        admin = session(adminId, "asst-admin", Role.ADMIN);
    }

    @Test
    @DisplayName("AP-09: 대화가 없으면 빈 목록과 기준 영업일, 사용자 이름")
    void emptyHistory() throws Exception {
        mockMvc.perform(get("/api/assistant/messages").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.businessDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.userName").value("asst-admin"))
                .andExpect(jsonPath("$.data.messages", hasSize(0)));
    }

    @Test
    @DisplayName("AP-09: 오늘 대화의 USER·ASSISTANT만 순서대로, 시각은 서울(+09:00)")
    void historyInOrder() throws Exception {
        row(adminId, TODAY.toString(), "USER", "9층 청소 상태 어때?", 1);
        row(adminId, TODAY.toString(), "ASSISTANT", "9층은 8실 중 5실이 청소 완료입니다.", 2);
        row(adminId, TODAY.toString(), "TOOL", "{\"rooms\":8}", 3);
        row(adminId, TODAY.toString(), "SYSTEM", "지시문", 4);
        row(adminId, TODAY.toString(), "USER", "그중 빈 방은?", 5);

        mockMvc.perform(get("/api/assistant/messages").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messages[*].type").value(contains("USER", "ASSISTANT", "USER")))
                .andExpect(jsonPath("$.data.messages[0].content").value("9층 청소 상태 어때?"))
                .andExpect(jsonPath("$.data.messages[1].content").value("9층은 8실 중 5실이 청소 완료입니다."))
                .andExpect(jsonPath("$.data.messages[0].createdAt").value("2026-12-04T13:58:00+09:00"));
    }

    @Test
    @DisplayName("AP-09: 읽을 때 이 계정의 다른 영업일 대화를 지우고, 다른 계정 대화는 남긴다")
    void deletesOtherDays() throws Exception {
        row(adminId, YESTERDAY, "USER", "어제 질문", 1);
        row(adminId, TODAY.toString(), "USER", "오늘 질문", 1);
        row(otherId, YESTERDAY, "USER", "다른 계정 어제 질문", 1);

        mockMvc.perform(get("/api/assistant/messages").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messages[*].content").value(contains("오늘 질문")));

        assertThat(count(adminId + ":" + YESTERDAY)).isZero();
        assertThat(count(otherId + ":" + YESTERDAY)).isEqualTo(1);
    }

    @Test
    @DisplayName("AP-09: 관리자만 볼 수 있다")
    void adminOnly() throws Exception {
        long housekeeperId = user("asst-hk", Role.HOUSEKEEPING);

        mockMvc.perform(get("/api/assistant/messages").session(session(housekeeperId, "asst-hk", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("save는 질문·요약 두 줄을 이어지는 번호로 넣고, historyFor는 Spring AI 메시지로 돌려준다")
    void saveAndHistoryFor() {
        row(adminId, YESTERDAY, "USER", "어제 질문", 1);
        assistantHistoryService.save(adminId, TODAY, "첫 질문", "첫 답");
        assistantHistoryService.save(adminId, TODAY, "둘째 질문", "둘째 답");

        List<Long> sequences = jdbcTemplate.queryForList("""
                SELECT sequence_id FROM spring_ai_chat_memory WHERE conversation_id = ? ORDER BY sequence_id
                """, Long.class, adminId + ":" + TODAY);
        assertThat(sequences).containsExactly(1L, 2L, 3L, 4L);

        List<Message> history = assistantHistoryService.historyFor(adminId, TODAY);

        assertThat(history).extracting(Message::getText).containsExactly("첫 질문", "첫 답", "둘째 질문", "둘째 답");
        assertThat(history.get(0)).isInstanceOf(UserMessage.class);
        assertThat(history.get(1)).isInstanceOf(AssistantMessage.class);
        assertThat(count(adminId + ":" + YESTERDAY)).isZero();
    }

    @Test
    @DisplayName("세션이 끝나면 그 계정 대화를 모두 지운다. 로그인 정보가 없는 세션은 아무것도 지우지 않는다")
    void sessionDestroyedDeletesUserHistory() {
        row(adminId, YESTERDAY, "USER", "어제 질문", 1);
        row(adminId, TODAY.toString(), "USER", "오늘 질문", 1);
        row(otherId, TODAY.toString(), "USER", "다른 계정 질문", 1);

        sessionListener.sessionDestroyed(new HttpSessionEvent(new MockHttpSession()));
        assertThat(total()).isEqualTo(3);

        sessionListener.sessionDestroyed(new HttpSessionEvent(admin));

        assertThat(count(adminId + ":" + YESTERDAY)).isZero();
        assertThat(count(adminId + ":" + TODAY)).isZero();
        assertThat(count(otherId + ":" + TODAY)).isEqualTo(1);
    }

    private long user(String loginId, Role role) {
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES (?, 'unused', ?, ?, true) ON CONFLICT (login_id) DO NOTHING
                """, loginId, loginId, role.name());
        return jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = ?", Long.class, loginId);
    }

    private static MockHttpSession session(long id, String loginId, Role role) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(LoginUser.SESSION_KEY, new LoginUser(id, loginId, loginId, role));
        return session;
    }

    private void row(long userId, String date, String type, String content, long sequence) {
        jdbcTemplate.update("""
                INSERT INTO spring_ai_chat_memory (conversation_id, content, type, "timestamp", sequence_id)
                VALUES (?, ?, ?, TIMESTAMP '2026-12-04 13:58:00', ?)
                """, userId + ":" + date, content, type, sequence);
    }

    private int count(String conversationId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM spring_ai_chat_memory WHERE conversation_id = ?",
                Integer.class, conversationId);
    }

    private int total() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM spring_ai_chat_memory", Integer.class);
    }
}
