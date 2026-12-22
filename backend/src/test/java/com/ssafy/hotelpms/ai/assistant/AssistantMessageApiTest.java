package com.ssafy.hotelpms.ai.assistant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.domain.FinalAnswer;
import com.ssafy.hotelpms.ai.assistant.domain.FinalAnswer.ReplyType;
import com.ssafy.hotelpms.ai.assistant.domain.FinalAnswer.Screen;
import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable;
import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable.Column;
import com.ssafy.hotelpms.ai.assistant.dto.Condition;
import com.ssafy.hotelpms.ai.assistant.dto.Link;
import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import com.ssafy.hotelpms.ai.llm.dto.ToolChatCall;
import com.ssafy.hotelpms.ai.llm.dto.ToolChatResult;
import com.ssafy.hotelpms.ai.llm.dto.ToolChatResult.Outcome;
import com.ssafy.hotelpms.ai.llm.service.LlmToolGateway;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AssistantMessageApiTest {

    private static final String TODAY = "2026-12-04";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    JsonMapper jsonMapper;

    @MockitoBean
    LlmToolGateway llmToolGateway;

    long adminId;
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
        jdbcTemplate.update("DELETE FROM ai_call_log WHERE feature = 'AI-3'");
        jdbcTemplate.update("UPDATE room_assignment SET ai_proposal_id = NULL WHERE ai_proposal_id IS NOT NULL");
        jdbcTemplate.update("UPDATE housekeeping_task SET ai_proposal_id = NULL WHERE ai_proposal_id IS NOT NULL");
        jdbcTemplate.update("DELETE FROM ai_proposal");
        adminId = user("msg-admin", Role.ADMIN);
        admin = session(adminId, "msg-admin", Role.ADMIN);
    }

    @Test
    @DisplayName("조회 답: 모델이 고른 도구의 표·건수·조건·링크를 붙이고, 질문과 요약을 대화 기록에 남긴다")
    void answerWithTable() throws Exception {
        answers(new FinalAnswer(ReplyType.ANSWER, " 오늘 도착 18건 중 미배정은 5건입니다. ", "findFrontList", Screen.FRONT),
                turn -> {
                    turn.add(output("findRoomStatus", "/rooms/status", 80));
                    turn.add(output("findFrontList", "/front", 5));
                });

        send(admin, "오늘 도착 중 미배정 몇 건?")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.question.content").value("오늘 도착 중 미배정 몇 건?"))
                .andExpect(jsonPath("$.data.question.userName").value("msg-admin"))
                .andExpect(jsonPath("$.data.answer.type").value("ANSWER"))
                .andExpect(jsonPath("$.data.answer.summary").value("오늘 도착 18건 중 미배정은 5건입니다."))
                .andExpect(jsonPath("$.data.answer.count").value(5))
                .andExpect(jsonPath("$.data.answer.table.rows", hasSize(1)))
                .andExpect(jsonPath("$.data.answer.table.rows[0].no").value("findFrontList"))
                .andExpect(jsonPath("$.data.answer.conditions[0].value").value("findFrontList 조건"))
                .andExpect(jsonPath("$.data.answer.links[*].path").value(contains("/front")))
                .andExpect(jsonPath("$.data.answer.proposals", hasSize(0)));

        assertThat(memory()).containsExactly("USER:오늘 도착 중 미배정 몇 건?",
                "ASSISTANT:오늘 도착 18건 중 미배정은 5건입니다.");
    }

    @Test
    @DisplayName("tableFrom이 없는 도구 이름이면 표가 있는 마지막 결과를 쓰고, 다른 경로의 화면 링크는 더한다")
    void fallsBackToLastTable() throws Exception {
        answers(new FinalAnswer(ReplyType.ANSWER, "9층은 8실 중 5실이 청소 완료입니다.", "noSuchTool", Screen.ROOM_STATUS),
                turn -> {
                    turn.add(output("findFrontList", "/front", 3));
                    turn.add(new ToolOutput("searchGuests", null, null, List.of(), List.of()));
                    turn.add(output("findHousekeepingProgress", "/housekeeping", 8));
                });

        send(admin, "9층 청소 어때?")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answer.count").value(8))
                .andExpect(jsonPath("$.data.answer.table.rows[0].no").value("findHousekeepingProgress"))
                .andExpect(jsonPath("$.data.answer.links[*].path").value(contains("/housekeeping", "/rooms/status")))
                .andExpect(jsonPath("$.data.answer.links[1].label").value("객실 상태에서 보기"));
    }

    @Test
    @DisplayName("UNSUPPORTED: 앞서 조회한 표는 붙이지 않고, 고른 화면 링크 하나만 준다")
    void unsupported() throws Exception {
        answers(new FinalAnswer(ReplyType.UNSUPPORTED, "예약 취소는 예약 화면에서 하십시오.", "", Screen.RESERVATIONS),
                turn -> turn.add(output("searchReservations", "/reservations", 1)));

        send(admin, "R-1 예약 취소해 줘")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answer.type").value("UNSUPPORTED"))
                .andExpect(jsonPath("$.data.answer.table").doesNotExist())
                .andExpect(jsonPath("$.data.answer.count").doesNotExist())
                .andExpect(jsonPath("$.data.answer.conditions", hasSize(0)))
                .andExpect(jsonPath("$.data.answer.links", hasSize(1)))
                .andExpect(jsonPath("$.data.answer.links[0].label").value("예약 목록에서 보기"))
                .andExpect(jsonPath("$.data.answer.links[0].path").value("/reservations"));
    }

    @Test
    @DisplayName("제안으로 멈추면 PROPOSAL, 정형 문장, 승인함 카드·링크. 제안 답은 캐시하지 않는다")
    void proposals() throws Exception {
        long move = proposal("ROOM_MOVE", """
                {"reservationId": 990000001, "reservationNo": "R-MSG-1", "fromRoomNo": "903", "rooms": []}
                """);
        long outOfOrder = proposal("OUT_OF_ORDER", """
                {"roomNo": "903", "startDate": "2026-12-04", "endDate": "2026-12-05", "outReason": "누수",
                 "affectedReservations": [
                   {"reservationId": 990000001, "reservationNo": "R-MSG-1", "roomMoveProposalId": %d},
                   {"reservationId": 990000002, "reservationNo": "R-MSG-2", "roomMoveProposalId": null}]}
                """.formatted(move));
        stops(turn -> {
            turn.addProposal(move);
            turn.addProposal(outOfOrder);
        });

        for (int i = 0; i < 2; i++) {
            send(admin, "903호 내일까지 고장 처리해 줘")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.answer.type").value("PROPOSAL"))
                    .andExpect(jsonPath("$.data.answer.summary").value("903호 고장 처리를 제안으로 등록했습니다. "
                            + "투숙객 객실 변경 제안 1건을 함께 등록했습니다. 옮길 호실이 없는 예약 1건은 직접 확인하십시오."))
                    .andExpect(jsonPath("$.data.answer.count").value(2))
                    .andExpect(jsonPath("$.data.answer.table").doesNotExist())
                    .andExpect(jsonPath("$.data.answer.proposals[*].id").value(contains((int) move, (int) outOfOrder)))
                    .andExpect(jsonPath("$.data.answer.proposals[*].kind").value(contains("ROOM_MOVE", "OUT_OF_ORDER")))
                    .andExpect(jsonPath("$.data.answer.links[0].path").value("/proposals"))
                    .andExpect(jsonPath("$.data.answer.links[0].query.kind").value("ROOM_MOVE"))
                    .andExpect(jsonPath("$.data.answer.links[0].query.status").value("PROPOSED"));
            jdbcTemplate.update("DELETE FROM spring_ai_chat_memory");
        }

        verify(llmToolGateway, times(2)).chat(any());
    }

    @Test
    @DisplayName("청소 배정 제안의 정형 문장과 승인함 링크")
    void cleaningProposals() throws Exception {
        long cleaning = proposal("HK_ASSIGN", "{\"roomNo\": \"903\", \"taskType\": \"CHECKOUT\", \"seq\": 1}");
        stops(turn -> turn.addProposal(cleaning));

        send(admin, "청소 배정해 줘")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answer.summary").value("청소 배정 제안 1건을 승인함에 등록했습니다."))
                .andExpect(jsonPath("$.data.answer.links[0].query.kind").value("HK_ASSIGN"));
    }

    @Test
    @DisplayName("객실 배정과 청소 배정을 함께 제안하면 종류별 건수를 쓴다")
    void roomAndCleaningProposals() throws Exception {
        long cleaning = proposal("HK_ASSIGN", "{\"roomNo\": \"903\", \"taskType\": \"CHECKOUT\", \"seq\": 1}");
        long room = proposal("ROOM_ASSIGN", """
                {"reservationId": 990000001, "reservationNo": "R-MSG-1", "rooms": []}
                """);
        stops(turn -> {
            turn.addProposal(room);
            turn.addProposal(cleaning);
        });

        send(admin, "객실이랑 청소 모두 배정해 줘")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answer.summary")
                        .value("객실 배정 제안 1건, 청소 배정 제안 1건을 승인함에 등록했습니다."));
    }

    @Test
    @DisplayName("같은 앞 대화·같은 질문이면 캐시에서 답하고 LLM을 부르지 않으며, 호출 기록에 cached로 남긴다")
    void cachedAnswer() throws Exception {
        long otherId = user("msg-admin2", Role.ADMIN);
        answers(new FinalAnswer(ReplyType.ANSWER, "판매 중지된 날은 없습니다.", "", Screen.NONE), turn -> { });

        send(admin, "이번 주 판매 중지 있어?").andExpect(status().isOk());
        send(session(otherId, "msg-admin2", Role.ADMIN), "이번 주 판매 중지 있어?")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.question.userName").value("msg-admin2"))
                .andExpect(jsonPath("$.data.answer.summary").value("판매 중지된 날은 없습니다."));

        verify(llmToolGateway, times(1)).chat(any());
        List<Map<String, Object>> logs = jdbcTemplate.queryForList("""
                SELECT input_summary, output, cached, success, created_by FROM ai_call_log WHERE feature = 'AI-3'
                """);
        assertThat(logs).singleElement().satisfies(log -> {
            assertThat(log.get("input_summary")).isEqualTo("이번 주 판매 중지 있어?");
            assertThat(log.get("output")).isEqualTo("판매 중지된 날은 없습니다.");
            assertThat(log.get("cached")).isEqualTo(true);
            assertThat(log.get("success")).isEqualTo(true);
            assertThat(log.get("created_by")).isEqualTo(otherId);
        });
        assertThat(count(otherId + ":" + TODAY)).isEqualTo(2);
    }

    @Test
    @DisplayName("도구 호출 상한은 422 I012, 하루 한도는 503 I013, 그 밖의 실패는 503 I011. 대화 기록에 남지 않는다")
    void failures() throws Exception {
        ends(Outcome.TOOL_LIMIT);
        send(admin, "실패 질문 1").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I012"));

        ends(Outcome.LIMIT_EXCEEDED);
        send(admin, "실패 질문 2").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("I013"));

        for (Outcome outcome : List.of(Outcome.DISABLED, Outcome.TOO_LARGE, Outcome.NO_TIME, Outcome.FAILED)) {
            ends(outcome);
            send(admin, "실패 질문 " + outcome).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("I011"));
        }

        answers(new FinalAnswer(ReplyType.ANSWER, " ", "", Screen.NONE), turn -> { });
        send(admin, "실패 질문 빈 답").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("I011"));

        assertThat(memory()).isEmpty();
    }

    @Test
    @DisplayName("빈 질문과 2,000자 초과는 400 C002, LLM을 부르지 않는다")
    void validation() throws Exception {
        send(admin, "  ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"))
                .andExpect(jsonPath("$.data[0].field").value("content"))
                .andExpect(jsonPath("$.data[0].message").value("질문을 입력하십시오"));
        send(admin, "가".repeat(2001)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].message").value("2,000자 이내로 입력하십시오"));

        verify(llmToolGateway, never()).chat(any());
    }

    @Test
    @DisplayName("질문의 전화번호·이메일은 가린 뒤 LLM·응답·대화 기록에 쓴다")
    void masksContacts() throws Exception {
        answers(new FinalAnswer(ReplyType.CLARIFY, "어느 기간을 볼까요?", "", Screen.NONE), turn -> { });

        send(admin, "010-1234-5678이나 guest@example.com 손님 예약 찾아 줘")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.question.content").value("[연락처]이나 [연락처] 손님 예약 찾아 줘"))
                .andExpect(jsonPath("$.data.answer.type").value("CLARIFY"));

        assertThat(lastCall().user()).isEqualTo("[연락처]이나 [연락처] 손님 예약 찾아 줘");
        assertThat(memory()).first().isEqualTo("USER:[연락처]이나 [연락처] 손님 예약 찾아 줘");
    }

    @Test
    @DisplayName("앞 대화는 최근 것부터 1,500자까지만 LLM에 보낸다. 지시문에는 영업일 날짜가 들어간다")
    void historyWindow() throws Exception {
        row("USER", "가".repeat(1000), 1);
        row("ASSISTANT", "나".repeat(600), 2);
        row("USER", "짧은 질문", 3);
        row("ASSISTANT", "짧은 답", 4);
        answers(new FinalAnswer(ReplyType.ANSWER, "네.", "", Screen.NONE), turn -> { });

        send(admin, "그중 재방문만").andExpect(status().isOk());

        ToolChatCall<?> call = lastCall();
        assertThat(call.history()).extracting(Message::getText)
                .containsExactly("나".repeat(600), "짧은 질문", "짧은 답");
        assertThat(call.system()).contains("오늘 2026-12-04(금)");
        assertThat(call.feature()).isEqualTo("AI-3");
        assertThat(call.requestedBy()).isEqualTo(adminId);
        assertThat(call.toolContext().get(AssistantTurn.KEY)).isInstanceOf(AssistantTurn.class);
    }

    @Test
    @DisplayName("관리자만 보낼 수 있다")
    void adminOnly() throws Exception {
        long housekeeperId = user("msg-hk", Role.HOUSEKEEPING);

        send(session(housekeeperId, "msg-hk", Role.HOUSEKEEPING), "오늘 내 담당?")
                .andExpect(status().isForbidden());
        verify(llmToolGateway, never()).chat(any());
    }

    private ResultActions send(MockHttpSession session, String content) throws Exception {
        return mockMvc.perform(post("/api/assistant/messages").session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonMapper.writeValueAsString(Map.of("content", content))));
    }

    private void answers(FinalAnswer answer, Consumer<AssistantTurn> tools) {
        when(llmToolGateway.chat(any())).thenAnswer(invocation -> {
            tools.accept(turnOf(invocation.getArgument(0)));
            return ToolChatResult.ok(answer, 1);
        });
    }

    private void stops(Consumer<AssistantTurn> tools) {
        when(llmToolGateway.chat(any())).thenAnswer(invocation -> {
            tools.accept(turnOf(invocation.getArgument(0)));
            return ToolChatResult.end(Outcome.STOPPED, 1);
        });
    }

    private void ends(Outcome outcome) {
        when(llmToolGateway.chat(any())).thenReturn(ToolChatResult.end(outcome, 0));
    }

    private static AssistantTurn turnOf(ToolChatCall<?> call) {
        return (AssistantTurn) call.toolContext().get(AssistantTurn.KEY);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private ToolChatCall<?> lastCall() {
        ArgumentCaptor<ToolChatCall> captor = ArgumentCaptor.forClass(ToolChatCall.class);
        verify(llmToolGateway).chat(captor.capture());
        return captor.getValue();
    }

    private static ToolOutput output(String tool, String path, int count) {
        AnswerTable table = AnswerTable.of(List.of(Column.of("no", "구분")),
                new ArrayList<>(List.of(Map.of("no", tool))));
        return new ToolOutput(tool, table, count, List.of(new Condition("구분", tool + " 조건")),
                List.of(new Link(tool + " 보기", path, Map.of())));
    }

    private long proposal(String kind, String payload) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO ai_proposal (kind, source_feature, batch_id, target_type, target_id,
                                         target_business_date, payload, reason, status, expires_at, created_at)
                VALUES (?, 'AI-3', ?, ?, 1, DATE '2026-12-04', ?::jsonb, '비서 요청', 'PROPOSED',
                        now() + interval '2 hours', now())
                RETURNING id
                """, Long.class, kind, UUID.randomUUID(), kind.equals("ROOM_MOVE") ? "RESERVATION" : "ROOM", payload);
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

    private void row(String type, String content, long sequence) {
        jdbcTemplate.update("""
                INSERT INTO spring_ai_chat_memory (conversation_id, content, type, "timestamp", sequence_id)
                VALUES (?, ?, ?, TIMESTAMP '2026-12-04 13:58:00', ?)
                """, adminId + ":" + TODAY, content, type, sequence);
    }

    private List<String> memory() {
        return jdbcTemplate.queryForList("""
                SELECT type || ':' || content FROM spring_ai_chat_memory WHERE conversation_id = ?
                ORDER BY sequence_id
                """, String.class, adminId + ":" + TODAY);
    }

    private int count(String conversationId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM spring_ai_chat_memory WHERE conversation_id = ?",
                Integer.class, conversationId);
    }
}
