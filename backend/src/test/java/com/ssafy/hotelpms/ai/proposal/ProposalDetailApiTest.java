package com.ssafy.hotelpms.ai.proposal;

import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.DLX;
import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.STD;
import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.SUP;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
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

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ProposalDetailApiTest {

    private static final String BATCH = "e1a7c3d2-0b4f-4a9e-b6c8-3d5f7a9b1c22";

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
    @DisplayName("객실 배정 상세: 원래 payload, 고칠 칸 roomId, 통과 조건, 청소 대기(담당자·순서), 겹치는 제안, 후보의 지금 상태")
    void detail_roomAssign() throws Exception {
        long hk = data.user("proposal-hk-park", Role.HOUSEKEEPING);
        long first = data.room("6101", STD, "DIRTY");
        long taken = data.room("6102", STD, "CLEAN");
        long broken = data.room("6103", STD, "CLEAN");
        data.assignedTask(first, hk, 1);
        long reservationId = reservation(STD, "2026-12-04", "2026-12-06");
        long otherReservation = reservation(STD, "2026-12-04", "2026-12-06");
        data.assignment(otherReservation, taken, "2026-12-05", "2026-12-07");
        data.outOfOrder(broken, "2026-12-05", "2026-12-05");
        long proposalId = data.proposal(Proposal.roomAssign(reservationId, 0)
                .payload(roomsPayload(reservationId, first, taken, broken)));
        long otherGuest = data.guest("최유나");
        long competitor = reservation(STD, "2026-12-04", "2026-12-05");
        views.put(competitor, ProposalTestData.view(competitor, otherGuest, STD, "2026-12-04", "2026-12-05", 0));
        long competing = data.proposal(Proposal.roomAssign(competitor, 0).payload("""
                {"guestId": %d, "rooms": [{"rank": 1, "roomId": %d}]}
                """.formatted(otherGuest, first)));

        mockMvc.perform(get("/api/proposals/{id}", proposalId).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(proposalId))
                .andExpect(jsonPath("$.data.kind").value("ROOM_ASSIGN"))
                .andExpect(jsonPath("$.data.detail.roomNo").value("6101"))
                .andExpect(jsonPath("$.data.payload.reservationId").value(reservationId))
                .andExpect(jsonPath("$.data.approvedPayload").value(nullValue()))
                .andExpect(jsonPath("$.data.editable").value("roomId"))
                .andExpect(jsonPath("$.data.checks.passed").value(contains("TYPE", "DATES", "OUT_OF_ORDER")))
                .andExpect(jsonPath("$.data.checks.cleaning.roomNo").value("6101"))
                .andExpect(jsonPath("$.data.checks.cleaning.hkStatus").value("DIRTY"))
                .andExpect(jsonPath("$.data.checks.cleaning.assigneeName").value("proposal-hk-park"))
                .andExpect(jsonPath("$.data.checks.cleaning.seq").value(1))
                .andExpect(jsonPath("$.data.checks.overlaps", hasSize(1)))
                .andExpect(jsonPath("$.data.checks.overlaps[0].proposalId").value(competing))
                .andExpect(jsonPath("$.data.checks.overlaps[0].roomNo").value("6101"))
                .andExpect(jsonPath("$.data.checks.overlaps[0].guestName").value("최유나"))
                .andExpect(jsonPath("$.data.candidates[*].roomNo").value(contains("6101", "6102", "6103")))
                .andExpect(jsonPath("$.data.candidates[0].readiness").value("AFTER_CLEANING"))
                .andExpect(jsonPath("$.data.candidates[0].available").value(true))
                .andExpect(jsonPath("$.data.candidates[0].matched").value(contains("HIGH_FLOOR")))
                .andExpect(jsonPath("$.data.candidates[1].readiness").value("READY"))
                .andExpect(jsonPath("$.data.candidates[1].available").value(false))
                .andExpect(jsonPath("$.data.candidates[2].available").value(false))
                .andExpect(jsonPath("$.data.batch", hasSize(0)));
    }

    @Test
    @DisplayName("고친 호실이 기준: 하위 타입이면 TYPE 빠짐, 고장이면 OUT_OF_ORDER 빠짐")
    void detail_approvedRoom() throws Exception {
        long first = data.room("6101", SUP, "CLEAN");
        long lower = data.room("6102", STD, "CLEAN");
        data.outOfOrder(lower, "2026-12-04", "2026-12-04");
        long reservationId = reservation(SUP, "2026-12-04", "2026-12-06");
        long proposalId = data.proposal(Proposal.roomAssign(reservationId, 0)
                .payload(roomsPayload(reservationId, first)).approvedPayload("{\"roomId\": " + lower + "}"));

        mockMvc.perform(get("/api/proposals/{id}", proposalId).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.modified").value(true))
                .andExpect(jsonPath("$.data.approvedPayload.roomId").value(lower))
                .andExpect(jsonPath("$.data.checks.passed").value(contains("DATES")))
                .andExpect(jsonPath("$.data.checks.cleaning").value(nullValue()));
    }

    @Test
    @DisplayName("객실 변경: 준비된 호실이면 CLEAN 통과, 같은 묶음의 고장 처리 제안을 잇는 batch")
    void detail_roomMove_batch() throws Exception {
        long broken = data.room("6301", DLX, "CLEAN");
        long target = data.room("6302", DLX, "INSPECTED");
        long reservationId = reservation(DLX, "2026-12-02", "2026-12-06");
        long outOfOrder = data.proposal(Proposal.of("OUT_OF_ORDER", "ROOM", broken, null).source("AI-3")
                .batch(BATCH).expiresAt("2099-01-01T00:00:00+09:00")
                .payload("{\"roomId\": " + broken + ", \"roomNo\": \"6301\"}"));
        long move = data.proposal(Proposal.of("ROOM_MOVE", "RESERVATION", reservationId, 0).source("AI-3")
                .batch(BATCH).expiresAt("2099-01-01T00:00:00+09:00").payload("""
                        {"reservationId": %d, "reservationNo": "R-PRP-9", "guestId": %d,
                         "reservationStatus": "IN_HOUSE", "fromRoomId": %d, "moveDate": "2026-12-04",
                         "checkOutDate": "2026-12-06", "cause": "OUT_OF_ORDER", "outOfOrderProposalId": %d,
                         "rooms": [{"rank": 1, "roomId": %d, "matched": []}]}
                        """.formatted(reservationId, guestId, broken, outOfOrder, target)));

        mockMvc.perform(get("/api/proposals/{id}", move).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.detail.remainingNights").value(2))
                .andExpect(jsonPath("$.data.detail.fromRoomNo").value("6301"))
                .andExpect(jsonPath("$.data.checks.passed").value(contains("TYPE", "DATES", "OUT_OF_ORDER", "CLEAN")))
                .andExpect(jsonPath("$.data.batch", hasSize(1)))
                .andExpect(jsonPath("$.data.batch[0].id").value(outOfOrder))
                .andExpect(jsonPath("$.data.batch[0].title").value("6301호 고장 처리"));

        mockMvc.perform(get("/api/proposals/{id}", outOfOrder).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.editable").value(nullValue()))
                .andExpect(jsonPath("$.data.checks").value(nullValue()))
                .andExpect(jsonPath("$.data.candidates").value(nullValue()))
                .andExpect(jsonPath("$.data.batch[0].title").value("R-PRP-9 객실 변경(6301 → 6302)"));
    }

    @Test
    @DisplayName("청소 배정은 담당자만 고칠 수 있음. 대상이 바뀐 제안은 열 때 EXPIRED, 없는 제안은 404")
    void detail_hkAndExpiredAndMissing() throws Exception {
        long room = data.room("6201", STD, "DIRTY");
        long task = data.task(room, "UNASSIGNED", 1);
        long hkProposal = data.proposal(Proposal.of("HK_ASSIGN", "HOUSEKEEPING_TASK", task, 1).source("AI-2"));
        long reservationId = reservation(STD, "2026-12-04", "2026-12-06");
        long stale = data.proposal(Proposal.roomAssign(reservationId, 7));

        mockMvc.perform(get("/api/proposals/{id}", hkProposal).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.editable").value("assigneeId"))
                .andExpect(jsonPath("$.data.status").value("PROPOSED"));
        mockMvc.perform(get("/api/proposals/{id}", stale).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("EXPIRED"))
                .andExpect(jsonPath("$.data.selectable").value(false));
        mockMvc.perform(get("/api/proposals/{id}", 999_999_999L).session(admin))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("C003"));
    }

    private String roomsPayload(long reservationId, long... roomIds) {
        StringBuilder rooms = new StringBuilder();
        for (int i = 0; i < roomIds.length; i++) {
            rooms.append(i == 0 ? "" : ", ").append("""
                    {"rank": %d, "roomId": %d, "matched": ["HIGH_FLOOR"], "score": 1, "upgrade": false}
                    """.formatted(i + 1, roomIds[i]));
        }
        return """
                {"requestedBy": %d, "reservationId": %d, "reservationNo": "R-PRP-%d", "guestId": %d,
                 "roomTypeCode": "STD", "checkInDate": "2026-12-04", "checkOutDate": "2026-12-06", "eta": "15:00",
                 "rooms": [%s]}
                """.formatted(adminId, reservationId, reservationId, guestId, rooms);
    }

    private long reservation(long roomTypeId, String checkIn, String checkOut) {
        long id = data.reservation(guestId, roomTypeId, checkIn, checkOut);
        views.put(id, ProposalTestData.view(id, guestId, roomTypeId, checkIn, checkOut, 0));
        return id;
    }
}
