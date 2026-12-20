package com.ssafy.hotelpms.ai.proposal;

import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.DLX;
import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.STD;
import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.STE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.ai.proposal.ProposalTestData.Proposal;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ProposalQueryApiTest {

    private static final String BATCH_A = "5b0c1f9e-2a51-4d7e-9a43-7c2f0f1e8a10";
    private static final String BATCH_B = "e1a7c3d2-0b4f-4a9e-b6c8-3d5f7a9b1c22";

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
        guestId = data.guest("박지훈");
    }

    @Test
    @DisplayName("AP-03: 네 종류 순서, 종류별 PROPOSED 수, 최근 묶음(묶음 안 PROPOSED 수·요청한 사람), 버전이 바뀐 제안은 만료하고 세지 않음")
    void summary() throws Exception {
        long r1 = reservation(STD, "2026-12-04", "2026-12-06", 0);
        long r2 = reservation(STD, "2026-12-04", "2026-12-06", 0);
        long r3 = reservation(STD, "2026-12-04", "2026-12-06", 2);
        long room = data.room("6101", STD, "CLEAN");
        String requested = "{\"requestedBy\": " + adminId + "}";
        data.proposal(Proposal.roomAssign(r1, 0).batch(BATCH_A).payload(requested)
                .createdAt("2026-12-04T12:31:00+09:00"));
        data.proposal(Proposal.roomAssign(r2, 0).batch(BATCH_A).payload(requested)
                .createdAt("2026-12-04T12:31:00+09:00"));
        long stale = data.proposal(Proposal.roomAssign(r3, 1).batch(BATCH_A).payload(requested));
        data.proposal(Proposal.of("OUT_OF_ORDER", "ROOM", room, null).source("AI-3").batch(BATCH_B)
                .payload(requested).expiresAt("2099-01-01T00:00:00+09:00").createdAt("2026-12-04T13:02:00+09:00"));
        data.proposal(Proposal.of("ROOM_MOVE", "RESERVATION", r1, 0).source("AI-3").batch(BATCH_B)
                .payload(requested).expiresAt("2099-01-01T00:00:00+09:00").createdAt("2026-12-04T13:02:00+09:00"));

        mockMvc.perform(get("/api/proposals/summary").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.proposedCount").value(4))
                .andExpect(jsonPath("$.data.kinds[*].kind")
                        .value(contains("ROOM_ASSIGN", "HK_ASSIGN", "OUT_OF_ORDER", "ROOM_MOVE")))
                .andExpect(jsonPath("$.data.kinds[0].proposedCount").value(2))
                .andExpect(jsonPath("$.data.kinds[0].latestBatch.batchId").value(BATCH_A))
                .andExpect(jsonPath("$.data.kinds[0].latestBatch.targetBusinessDate").value("2026-12-04"))
                .andExpect(jsonPath("$.data.kinds[0].latestBatch.proposedCount").value(2))
                .andExpect(jsonPath("$.data.kinds[0].latestBatch.requestedByName").value("proposal-admin"))
                .andExpect(jsonPath("$.data.kinds[1].proposedCount").value(0))
                .andExpect(jsonPath("$.data.kinds[1].latestBatch").value(nullValue()))
                .andExpect(jsonPath("$.data.kinds[2].latestBatch.batchId").value(BATCH_B))
                .andExpect(jsonPath("$.data.kinds[2].latestBatch.proposedCount").value(2))
                .andExpect(jsonPath("$.data.kinds[3].proposedCount").value(1));

        assertThat(data.status(stale)).isEqualTo("EXPIRED");
    }

    @Test
    @DisplayName("AP-04 객실 배정 탭: 도착 일시 순(06시 전 ETA는 다음 날), 게스트 이름, 대안 최대 2, 확인(업그레이드·청소 대기·통과), 고친 호실")
    void list_roomAssign() throws Exception {
        long dirty = data.room("6101", STD, "DIRTY");
        long clean = data.room("6102", STD, "CLEAN");
        long alt1 = data.room("6103", STD, "CLEAN");
        long alt2 = data.room("6104", STD, "CLEAN");
        long alt3 = data.room("6105", STD, "CLEAN");
        long suite = data.room("6901", STE, "INSPECTED");
        long late = reservation(STD, "2026-12-04", "2026-12-06", 0);
        long early = reservation(STD, "2026-12-04", "2026-12-06", 0);
        long upgrade = reservation(STD, "2026-12-04", "2026-12-06", 0);
        long lateId = data.proposal(Proposal.roomAssign(late, 0).payload(roomAssignPayload(late, "02:00",
                dirty, alt1, alt2, alt3)).approvedPayload("{\"roomId\": " + clean + "}"));
        long earlyId = data.proposal(Proposal.roomAssign(early, 0).payload(roomAssignPayload(early, "15:00",
                dirty)));
        long upgradeId = data.proposal(Proposal.roomAssign(upgrade, 0).payload(roomAssignPayload(upgrade, "18:00",
                suite)));

        mockMvc.perform(get("/api/proposals").param("kind", "ROOM_ASSIGN").param("status", "PROPOSED,APPLY_FAILED")
                        .param("date", "2026-12-04").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.content[*].id").value(contains((int) earlyId, (int) upgradeId,
                        (int) lateId)))
                .andExpect(jsonPath("$.data.content[0].selectable").value(true))
                .andExpect(jsonPath("$.data.content[0].detail.guestName").value("박지훈"))
                .andExpect(jsonPath("$.data.content[0].detail.arrivalAt").value("2026-12-04T15:00:00+09:00"))
                .andExpect(jsonPath("$.data.content[0].detail.roomNo").value("6101"))
                .andExpect(jsonPath("$.data.content[0].detail.alternatives").value(hasSize(0)))
                .andExpect(jsonPath("$.data.content[0].detail.check").value("CLEANING_NEEDED"))
                .andExpect(jsonPath("$.data.content[0].modified").value(false))
                .andExpect(jsonPath("$.data.content[1].detail.check").value("UPGRADE"))
                .andExpect(jsonPath("$.data.content[1].detail.upgradeTypeCode").value("STE"))
                .andExpect(jsonPath("$.data.content[2].detail.arrivalAt").value("2026-12-05T02:00:00+09:00"))
                .andExpect(jsonPath("$.data.content[2].detail.roomNo").value("6101"))
                .andExpect(jsonPath("$.data.content[2].detail.alternatives[*].roomNo").value(contains("6103", "6104")))
                .andExpect(jsonPath("$.data.content[2].detail.approvedRoomNo").value("6102"))
                .andExpect(jsonPath("$.data.content[2].detail.check").value("PASS"))
                .andExpect(jsonPath("$.data.content[2].modified").value(true))
                .andExpect(jsonPath("$.data.content[2].requestedByName").value("proposal-admin"));
    }

    @Test
    @DisplayName("AP-04 청소 배정 탭: 담당자 이름·순서 순, 고친 담당자 이름")
    void list_hkAssign() throws Exception {
        long kim = data.user("proposal-hk-kim", Role.HOUSEKEEPING);
        long park = data.user("proposal-hk-park", Role.HOUSEKEEPING);
        long room1 = data.room("6201", STD, "DIRTY");
        long room2 = data.room("6202", STD, "DIRTY");
        long room3 = data.room("6203", STD, "DIRTY");
        long t1 = data.task(room1, "UNASSIGNED", 0);
        long t2 = data.task(room2, "UNASSIGNED", 0);
        long t3 = data.task(room3, "UNASSIGNED", 0);
        long parkFirst = data.proposal(hk(t1, room1, park, 1));
        long kimSecond = data.proposal(hk(t2, room2, kim, 2));
        long kimFirst = data.proposal(hk(t3, room3, kim, 1).approvedPayload("{\"assigneeId\": " + park + "}"));

        mockMvc.perform(get("/api/proposals").param("kind", "HK_ASSIGN").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id").value(contains((int) kimSecond, (int) parkFirst,
                        (int) kimFirst)))
                .andExpect(jsonPath("$.data.content[0].detail.assigneeName").value("proposal-hk-kim"))
                .andExpect(jsonPath("$.data.content[0].detail.roomNo").value("6202"))
                .andExpect(jsonPath("$.data.content[0].detail.taskType").value("CHECKOUT"))
                .andExpect(jsonPath("$.data.content[2].detail.approvedAssigneeName").value("proposal-hk-park"));
    }

    @Test
    @DisplayName("AP-04 고장 처리: 판매 재개일, 영향 예약의 게스트 이름(계약 ⑭), 같은 묶음 필터")
    void list_outOfOrder() throws Exception {
        long room = data.room("6301", DLX, "CLEAN");
        long affected = reservation(DLX, "2026-12-03", "2026-12-06", 0);
        data.proposal(Proposal.of("OUT_OF_ORDER", "ROOM", room, null).source("AI-3").batch(BATCH_B)
                .expiresAt("2099-01-01T00:00:00+09:00")
                .payload("""
                        {"roomId": %d, "roomNo": "6301", "roomTypeCode": "DLX", "startDate": "2026-12-04",
                         "endDate": "2026-12-05", "outReason": "에어컨 고장",
                         "affectedReservations": [{"reservationId": %d, "reservationNo": "R-PRP-1",
                                                   "status": "IN_HOUSE", "roomMoveProposalId": null}]}
                        """.formatted(room, affected)));
        data.proposal(Proposal.of("OUT_OF_ORDER", "ROOM", data.room("6302", DLX, "CLEAN"), null).source("AI-3"));

        mockMvc.perform(get("/api/proposals").param("batchId", BATCH_B).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].detail.resumeDate").value("2026-12-06"))
                .andExpect(jsonPath("$.data.content[0].detail.affectedCount").value(1))
                .andExpect(jsonPath("$.data.content[0].detail.affectedReservations[0].guestName").value("박지훈"))
                .andExpect(jsonPath("$.data.content[0].expiresAt").value(notNullValue()));
    }

    @Test
    @DisplayName("AP-04 처리 완료 탭: 처리 시각(없으면 만든 시각) 최신 순, 처리자 이름, 페이지")
    void list_processed() throws Exception {
        long r1 = reservation(STD, "2026-12-04", "2026-12-06", 0);
        long r2 = reservation(STD, "2026-12-04", "2026-12-06", 0);
        long r3 = reservation(STD, "2026-12-04", "2026-12-06", 0);
        long applied = data.proposal(Proposal.roomAssign(r1, 0).status("APPLIED"));
        long expired = data.proposal(Proposal.roomAssign(r2, 0).status("EXPIRED")
                .createdAt("2026-12-04T12:00:00+09:00"));
        long rejected = data.proposal(Proposal.roomAssign(r3, 0).status("REJECTED"));
        review(applied, "2026-12-04T13:00:00+09:00");
        review(rejected, "2026-12-04T11:00:00+09:00");

        mockMvc.perform(get("/api/proposals").param("status", "APPLIED,REJECTED,EXPIRED,APPLY_FAILED")
                        .param("size", "2").session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.content[*].id").value(contains((int) applied, (int) expired)))
                .andExpect(jsonPath("$.data.content[0].reviewedByName").value("proposal-admin"))
                .andExpect(jsonPath("$.data.content[0].selectable").value(false))
                .andExpect(jsonPath("$.data.content[1].reviewedByName").value(nullValue()));
    }

    @Test
    @DisplayName("AP-04 입력 오류 C002(없는 kind·status, size 201), 하우스키핑은 403")
    void list_invalidInput() throws Exception {
        expectBadRequest(get("/api/proposals").param("kind", "BREAKFAST"));
        expectBadRequest(get("/api/proposals").param("status", "PROPOSED,DONE"));
        expectBadRequest(get("/api/proposals").param("size", "201"))
                .andExpect(jsonPath("$.data[0].field").value("size"));
        mockMvc.perform(get("/api/proposals/summary").session(data.login("proposal-hk", Role.HOUSEKEEPING)))
                .andExpect(status().isForbidden());
    }

    private ResultActions expectBadRequest(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.session(admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("C002"));
    }

    private void review(long proposalId, String at) {
        jdbcTemplate.update("UPDATE ai_proposal SET reviewed_by = ?, reviewed_at = ?::timestamptz WHERE id = ?",
                adminId, at, proposalId);
    }

    private Proposal hk(long taskId, long roomId, long assigneeId, int seq) {
        return Proposal.of("HK_ASSIGN", "HOUSEKEEPING_TASK", taskId, 0).source("AI-2").payload("""
                {"taskId": %d, "roomId": %d, "floor": 62, "taskType": "CHECKOUT", "priority": "CHECKOUT",
                 "assigneeId": %d, "seq": %d, "memoSummary": null}
                """.formatted(taskId, roomId, assigneeId, seq));
    }

    private String roomAssignPayload(long reservationId, String eta, long... roomIds) {
        StringBuilder rooms = new StringBuilder();
        for (int i = 0; i < roomIds.length; i++) {
            rooms.append(i == 0 ? "" : ", ").append("""
                    {"rank": %d, "roomId": %d, "matched": [], "score": 1, "upgrade": false}
                    """.formatted(i + 1, roomIds[i]));
        }
        return """
                {"requestedBy": %d, "reservationId": %d, "reservationNo": "R-PRP-%d", "guestId": %d,
                 "roomTypeCode": "STD", "checkInDate": "2026-12-04", "checkOutDate": "2026-12-06", "eta": "%s",
                 "specialRequest": "고층 희망", "preferences": ["HIGH_FLOOR"], "preferenceParsed": true,
                 "rooms": [%s]}
                """.formatted(adminId, reservationId, reservationId, guestId, eta, rooms);
    }

    private long reservation(long roomTypeId, String checkIn, String checkOut, int version) {
        long id = data.reservation(guestId, roomTypeId, checkIn, checkOut);
        views.put(id, ProposalTestData.view(id, guestId, roomTypeId, checkIn, checkOut, version));
        return id;
    }
}
