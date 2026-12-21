package com.ssafy.hotelpms.operations.housekeeping;

import static com.ssafy.hotelpms.operations.housekeeping.HousekeepingTestData.STD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.common.auth.domain.Role;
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

// OP-64 고장 알리기
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class IssueReportApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    HousekeepingTestData data;
    MockHttpSession park;
    long parkId;

    @BeforeEach
    void setUp() {
        data = new HousekeepingTestData(jdbcTemplate);
        data.resetBase();
        park = data.login("issue-hk-park", "박미숙", Role.HOUSEKEEPING);
        parkId = data.user("issue-hk-park", "박미숙", Role.HOUSEKEEPING);
    }

    @Test
    @DisplayName("메모 끝에 [시각 이름] 내용 한 줄을 덧붙임. 줄바꿈은 공백으로, 감사 로그 UPDATE에 전후 메모")
    void report_appendsLine() throws Exception {
        long room = data.room("5101", STD, "DIRTY");
        data.memo(room, "창가 쪽 콘센트 헐거움");

        report(room, park, "욕실 배수가\\n느림").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roomId").value(room))
                .andExpect(jsonPath("$.data.roomNo").value("5101"))
                .andExpect(jsonPath("$.data.appendedLine")
                        .value(matchesPattern("\\[\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2} 박미숙] 욕실 배수가 느림")));

        String memo = memo(room);
        assertThat(memo).startsWith("창가 쪽 콘센트 헐거움\n[");
        assertThat(memo).endsWith("박미숙] 욕실 배수가 느림");
        Map<String, Object> audit = jdbcTemplate.queryForMap("""
                SELECT actor_id, before->>'memo' AS before_memo, after->>'memo' AS after_memo FROM audit_log
                WHERE target_type = 'ROOM' AND target_id = ? AND action = 'UPDATE' ORDER BY id DESC LIMIT 1
                """, room);
        assertThat(audit.get("actor_id")).isEqualTo(parkId);
        assertThat(audit.get("before_memo")).isEqualTo("창가 쪽 콘센트 헐거움");
        assertThat(audit.get("after_memo")).isEqualTo(memo);
    }

    @Test
    @DisplayName("메모가 비어 있으면 그 줄만 남고, 관리자도 쓸 수 있음")
    void report_emptyMemo_admin() throws Exception {
        long room = data.room("5101", STD, "DIRTY");

        report(room, data.login("issue-admin", "김지현", Role.ADMIN), "에어컨 소음").andExpect(status().isOk());
        assertThat(memo(room)).matches("\\[[^]]+ 김지현] 에어컨 소음");
    }

    @Test
    @DisplayName("내용이 비거나 200자를 넘으면 400, 없는 호실 404")
    void report_errors() throws Exception {
        long room = data.room("5101", STD, "DIRTY");

        report(room, park, "  ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("memo"))
                .andExpect(jsonPath("$.data[0].message").value("내용을 입력하십시오"));
        report(room, park, "가".repeat(201)).andExpect(status().isBadRequest());
        report(Long.MAX_VALUE, park, "배수 느림").andExpect(status().isNotFound());
        assertThat(memo(room)).isNull();
    }

    private ResultActions report(long roomId, MockHttpSession session, String memo) throws Exception {
        return mockMvc.perform(post("/api/rooms/{id}/issue-reports", roomId).session(session)
                .contentType(MediaType.APPLICATION_JSON).content("{\"memo\": \"%s\"}".formatted(memo)));
    }

    private String memo(long roomId) {
        return jdbcTemplate.queryForObject("SELECT memo FROM room WHERE id = ?", String.class, roomId);
    }
}
