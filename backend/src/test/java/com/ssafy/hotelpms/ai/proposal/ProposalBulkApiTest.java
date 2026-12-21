package com.ssafy.hotelpms.ai.proposal;

import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.STD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.ai.proposal.ProposalTestData.Proposal;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.TouchCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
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
class ProposalBulkApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoSpyBean
    SalesContractService salesContract;

    ProposalTestData data;
    MockHttpSession admin;
    long adminId;
    Map<Long, ReservationView> views;
    long guestId;

    @BeforeEach
    void setUp() {
        data = new ProposalTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("proposal-admin", Role.ADMIN);
        adminId = data.user("proposal-admin", Role.ADMIN);
        views = new ConcurrentHashMap<>();
        doAnswer(invocation -> ((Collection<?>) invocation.getArgument(0)).stream()
                .map(views::get)
                .filter(Objects::nonNull)
                .toList())
                .when(salesContract).findReservations(anyCollection());
        doAnswer(invocation -> {
            TouchCommand command = invocation.getArgument(0);
            ReservationView v = views.get(command.reservationId());
            return new ReservationSummary(v.reservationId(), v.reservationNo(), v.status(), v.guestId(),
                    v.bookedRoomTypeId(), v.roomTypeId(), v.checkInDate(), v.checkOutDate(), v.version() + 1);
        }).when(salesContract).touchForAssignment(any());
        guestId = data.guest("박지훈");
    }

    @Test
    @DisplayName("AP-07: 요청 순서대로 건마다 처리, 호실이 찬 건(I003)도 APPLY_FAILED로 남김, 이미 처리됨·만료·없음은 결과에만")
    void approveAll() throws Exception {
        long room1 = data.room("6101", STD, "CLEAN");
        long room2 = data.room("6102", STD, "CLEAN");
        long ok = roomAssign(reservation(0), 0, room1);
        long takenReservation = reservation(0);
        long taken = roomAssign(takenReservation, 0, room2);
        data.assignment(reservation(0), room2, "2026-12-05", "2026-12-07");
        long applied = data.proposal(Proposal.roomAssign(reservation(0), 0).status("APPLIED"));
        long stale = roomAssign(reservation(4), 3, data.room("6103", STD, "CLEAN"));

        bulkApprove("[%d, %d, %d, 999999999, %d]".formatted(ok, taken, applied, stale))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appliedCount").value(1))
                .andExpect(jsonPath("$.data.failedCount").value(4))
                .andExpect(jsonPath("$.data.results[*].id").value(contains((int) ok, (int) taken, (int) applied,
                        999999999, (int) stale)))
                .andExpect(jsonPath("$.data.results[*].status").value(contains("APPLIED", "APPLY_FAILED", "APPLIED",
                        null, "EXPIRED")))
                .andExpect(jsonPath("$.data.results[*].code").value(contains("SUCCESS", "I003", "I001", "C003",
                        "I002")))
                .andExpect(jsonPath("$.data.results[0].message").value("6101호를 배정했습니다"))
                .andExpect(jsonPath("$.data.results[1].message").value("6102호가 그사이 배정되었습니다. 다른 호실을 고르십시오."));

        assertThat(jdbcTemplate.queryForObject("SELECT apply_result FROM ai_proposal WHERE id = ?", String.class,
                taken)).isEqualTo("6102호가 그사이 배정되었습니다. 다른 호실을 고르십시오.");
    }

    @Test
    @DisplayName("AP-07: 모두 실패해도 200, ids 비었거나 100건 넘으면 C002")
    void approveAll_validation() throws Exception {
        bulkApprove("[999999999]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.appliedCount").value(0));
        bulkApprove("[]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("ids"));
        String many = LongStream.rangeClosed(1, 101).mapToObj(Long::toString).collect(Collectors.joining(", "));
        bulkApprove("[" + many + "]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].message").value("한 번에 100건까지 승인할 수 있습니다"));
    }

    @Test
    @DisplayName("AP-08: PROPOSED만 REJECTED·처리자·사유, 감사 로그 REJECT, 나머지는 skipped(I001·I002·C003), 데이터 그대로")
    void reject() throws Exception {
        long room = data.room("6101", STD, "CLEAN");
        long first = roomAssign(reservation(0), 0, room);
        long second = roomAssign(reservation(0), 0, room);
        long applied = data.proposal(Proposal.roomAssign(reservation(0), 0).status("APPLIED"));
        long stale = roomAssign(reservation(2), 1, room);

        reject("""
                {"ids": [%d, %d, %d, %d, 999999999], "reason": "OTHER", "memo": "게스트가 저층 원함"}
                """.formatted(first, second, applied, stale))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rejectedCount").value(2))
                .andExpect(jsonPath("$.data.skipped", hasSize(3)))
                .andExpect(jsonPath("$.data.skipped[*].code").value(contains("I001", "I002", "C003")))
                .andExpect(jsonPath("$.data.skipped[0].status").value("APPLIED"))
                .andExpect(jsonPath("$.data.skipped[2].status").value(nullValue()));

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, reviewed_by, apply_result FROM ai_proposal WHERE id = ?", first);
        assertThat(row.get("status")).isEqualTo("REJECTED");
        assertThat(row.get("reviewed_by")).isEqualTo(adminId);
        assertThat(row.get("apply_result")).isEqualTo("거절: 기타 · 게스트가 저층 원함");
        assertThat(data.status(second)).isEqualTo("REJECTED");
        assertThat(data.status(stale)).isEqualTo("EXPIRED");
        Map<String, Object> audit = jdbcTemplate.queryForMap("""
                SELECT actor_id, reason FROM audit_log
                WHERE target_type = 'AI_PROPOSAL' AND target_id = ? AND action = 'REJECT'
                """, first);
        assertThat(audit.get("actor_id")).isEqualTo(adminId);
        assertThat(audit.get("reason")).isEqualTo("기타 · 게스트가 저층 원함");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM room_assignment WHERE room_id = ?",
                Integer.class, room)).isZero();
    }

    @Test
    @DisplayName("AP-08 입력 오류: 사유 없음(reason), 기타인데 메모 없음(memo), ids 빔")
    void reject_validation() throws Exception {
        long proposal = roomAssign(reservation(0), 0, data.room("6101", STD, "CLEAN"));

        reject("{\"ids\": [%d]}".formatted(proposal))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("reason"))
                .andExpect(jsonPath("$.data[0].message").value("사유를 고르십시오"));
        reject("{\"ids\": [%d], \"reason\": \"OTHER\", \"memo\": \"  \"}".formatted(proposal))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("memo"))
                .andExpect(jsonPath("$.data[0].message").value("기타 사유를 입력하십시오"));
        reject("{\"ids\": [], \"reason\": \"ROOM_STATUS\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data[0].field").value("ids"));
        reject("{\"ids\": [%d], \"reason\": \"ROOM_STATUS\"}".formatted(proposal))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rejectedCount").value(1));
        assertThat(jdbcTemplate.queryForObject("SELECT apply_result FROM ai_proposal WHERE id = ?", String.class,
                proposal)).isEqualTo("거절: 호실 상태 문제");
    }

    private ResultActions bulkApprove(String ids) throws Exception {
        return mockMvc.perform(post("/api/proposals/approve").session(admin)
                .contentType(MediaType.APPLICATION_JSON).content("{\"ids\": " + ids + "}"));
    }

    private ResultActions reject(String body) throws Exception {
        return mockMvc.perform(post("/api/proposals/reject").session(admin)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long roomAssign(long reservation, int version, long roomId) {
        return data.proposal(Proposal.roomAssign(reservation, version).payload("""
                {"requestedBy": %d, "reservationId": %d, "guestId": %d, "roomTypeCode": "STD",
                 "checkInDate": "2026-12-05", "checkOutDate": "2026-12-07", "rooms": [{"rank": 1, "roomId": %d}]}
                """.formatted(adminId, reservation, guestId, roomId)));
    }

    private long reservation(int version) {
        long id = data.reservation(guestId, STD, "2026-12-05", "2026-12-07");
        views.put(id, ProposalTestData.view(id, guestId, STD, "2026-12-05", "2026-12-07", version));
        return id;
    }
}
