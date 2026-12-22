package com.ssafy.hotelpms.ai.proposal;

import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.STD;
import static com.ssafy.hotelpms.ai.proposal.ProposalTestData.SUP;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.ai.proposal.ProposalTestData.Proposal;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.OutOfOrderCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.TouchCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.UpgradeCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import com.ssafy.hotelpms.sales.SalesContractService;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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

// 비서가 만드는 고장 처리(OUT_OF_ORDER)·객실 변경(ROOM_MOVE) 제안의 승인 적용
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AssistantProposalApplyApiTest {

    private static final LocalDate DEC_05 = LocalDate.parse("2026-12-05");
    private static final LocalDate DEC_06 = LocalDate.parse("2026-12-06");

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
    long reservationId;
    long broken;
    long spare;

    @BeforeEach
    void setUp() {
        data = new ProposalTestData(jdbcTemplate);
        data.resetBase();
        admin = data.login("apply-admin", Role.ADMIN);
        adminId = data.user("apply-admin", Role.ADMIN);
        views = new ConcurrentHashMap<>();
        doAnswer(invocation -> ((Collection<?>) invocation.getArgument(0)).stream()
                .map(views::get)
                .filter(Objects::nonNull)
                .toList())
                .when(salesContract).findReservations(anyCollection());
        // 판매 쪽 대신: 버전 + 1
        doAnswer(invocation -> {
            TouchCommand command = invocation.getArgument(0);
            return bump(command.reservationId(), views.get(command.reservationId()).roomTypeId());
        }).when(salesContract).touchForAssignment(any());
        doAnswer(invocation -> {
            UpgradeCommand command = invocation.getArgument(0);
            return bump(command.reservationId(), command.newRoomTypeId());
        }).when(salesContract).upgrade(any());
        doNothing().when(salesContract).reduceForOutOfOrder(any());
        doReturn(List.of()).when(salesContract).findCounts(anyLong(), any(), any());

        guestId = data.guest("최민수");
        broken = data.room("6501", STD, "CLEAN");
        spare = data.room("6502", STD, "CLEAN");
        reservationId = reservation();
    }

    @Test
    @DisplayName("고장 처리 승인: 고장 등록, 재고 감소(계약 ③), APPLIED와 결과 문구, 감사 로그 사유 제안 #id")
    void outOfOrder_applies() throws Exception {
        long proposalId = outOfOrder(broken, "6501");

        approve(proposalId, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPLIED"))
                .andExpect(jsonPath("$.data.applyResult").value("6501호를 12월 5일~12월 6일 고장 처리했습니다"));

        Map<String, Object> row = jdbcTemplate.queryForMap("""
                SELECT start_date, end_date, reason, created_by FROM room_out_of_order WHERE room_id = ?
                """, broken);
        assertThat(row.get("start_date").toString()).isEqualTo("2026-12-05");
        assertThat(row.get("end_date").toString()).isEqualTo("2026-12-06");
        assertThat(row.get("reason")).isEqualTo("누수");
        assertThat(row.get("created_by")).isEqualTo(adminId);
        verify(salesContract).reduceForOutOfOrder(new OutOfOrderCommand(STD, DEC_05, DEC_06, adminId));
        assertThat(jdbcTemplate.queryForObject("""
                SELECT reason FROM audit_log WHERE target_type = 'ROOM_OUT_OF_ORDER' AND actor_id = ?
                ORDER BY id DESC LIMIT 1
                """, String.class, adminId)).isEqualTo("제안 #" + proposalId);
        assertThat(data.status(proposalId)).isEqualTo("APPLIED");
    }

    @Test
    @DisplayName("고장 처리를 객실 변경보다 먼저 승인하면 I007, APPLY_FAILED와 사유, 고장·재고는 그대로")
    void outOfOrder_beforeMove_applyFailed() throws Exception {
        data.assignment(reservationId, broken, "2026-12-05", "2026-12-07");
        long proposalId = outOfOrder(broken, "6501");

        approve(proposalId, null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I007"))
                .andExpect(jsonPath("$.message").value("적용하지 못했습니다. 배정된 예약이 있어 고장 처리할 수 없습니다. "
                        + "묶인 객실 변경 제안을 먼저 승인하십시오."));

        assertThat(data.status(proposalId)).isEqualTo("APPLY_FAILED");
        assertThat(applyResult(proposalId)).startsWith("적용하지 못했습니다. 배정된 예약이 있어");
        assertThat(outOfOrderCount(broken)).isZero();
        verify(salesContract, never()).reduceForOutOfOrder(any());
    }

    @Test
    @DisplayName("그사이 같은 기간에 고장이 잡혔으면 I007 '그 기간에 이미 고장이 잡혀 있습니다'")
    void outOfOrder_overlap_applyFailed() throws Exception {
        data.outOfOrder(broken, "2026-12-06", "2026-12-08");
        long proposalId = outOfOrder(broken, "6501");

        approve(proposalId, null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I007"))
                .andExpect(jsonPath("$.message").value("적용하지 못했습니다. 그 기간에 이미 고장이 잡혀 있습니다."));

        assertThat(data.status(proposalId)).isEqualTo("APPLY_FAILED");
        assertThat(outOfOrderCount(broken)).isEqualTo(1);
    }

    @Test
    @DisplayName("묶음: 객실 변경 → 고장 처리 순서로 승인하면 둘 다 APPLIED, 예약은 새 호실, 옛 배정은 해제")
    void bundle_moveThenOutOfOrder() throws Exception {
        long oldAssignment = data.assignment(reservationId, broken, "2026-12-05", "2026-12-07");
        UUID batch = UUID.randomUUID();
        long move = roomMove(reservationId, 3, "CONFIRMED", batch, spare);
        long outOfOrder = data.proposal(outOfOrderProposal(broken, "6501").batch(batch.toString()));

        approve(move, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPLIED"))
                .andExpect(jsonPath("$.data.applyResult")
                        .value(views.get(reservationId).reservationNo() + " 예약을 6502호로 옮겼습니다"));
        approve(outOfOrder, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPLIED"));

        Map<String, Object> assignment = jdbcTemplate.queryForMap("""
                SELECT room_id, ai_proposal_id, assigned_by FROM room_assignment
                WHERE reservation_id = ? AND released_at IS NULL
                """, reservationId);
        assertThat(assignment.get("room_id")).isEqualTo(spare);
        assertThat(assignment.get("ai_proposal_id")).isEqualTo(move);
        assertThat(assignment.get("assigned_by")).isEqualTo(adminId);
        assertThat(jdbcTemplate.queryForObject("SELECT released_at FROM room_assignment WHERE id = ?",
                Object.class, oldAssignment)).isNotNull();
        assertThat(outOfOrderCount(broken)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT reason FROM audit_log WHERE target_type = 'ROOM_ASSIGNMENT' AND actor_id = ?
                ORDER BY id DESC LIMIT 1
                """, String.class, adminId)).isEqualTo("제안 #" + move);
    }

    @Test
    @DisplayName("객실 변경을 다른 호실로 고쳐 승인하면 그 호실로, 상위 타입이면 무상 업그레이드 문구")
    void move_modifiedRoom_upgrade() throws Exception {
        long superior = data.room("6503", SUP, "CLEAN");
        long move = roomMove(reservationId, 3, "CONFIRMED", UUID.randomUUID(), spare);

        approve(move, "{\"roomId\": " + superior + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.modified").value(true))
                .andExpect(jsonPath("$.data.applyResult").value(views.get(reservationId).reservationNo()
                        + " 예약을 6503호로 옮겼습니다(SUP 무상 업그레이드)"));

        assertThat(jdbcTemplate.queryForObject("""
                SELECT room_id FROM room_assignment WHERE reservation_id = ? AND released_at IS NULL
                """, Long.class, reservationId)).isEqualTo(superior);
    }

    @Test
    @DisplayName("고른 호실이 그사이 배정됐으면 I003, 제안은 PROPOSED로 남는다")
    void move_roomTaken_staysProposed() throws Exception {
        long other = data.reservation(guestId, STD, "2026-12-05", "2026-12-07");
        views.put(other, ProposalTestData.view(other, guestId, STD, "2026-12-05", "2026-12-07", 3));
        data.assignment(other, spare, "2026-12-05", "2026-12-07");
        long move = roomMove(reservationId, 3, "CONFIRMED", UUID.randomUUID(), spare);

        approve(move, null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I003"))
                .andExpect(jsonPath("$.message").value("6502호가 그사이 배정되었습니다. 다른 호실을 고르십시오."));

        assertThat(data.status(move)).isEqualTo("PROPOSED");
    }

    @Test
    @DisplayName("제안 뒤 예약이 바뀌었으면(버전 다름) I002, EXPIRED")
    void move_versionChanged_expired() throws Exception {
        long move = roomMove(reservationId, 2, "CONFIRMED", UUID.randomUUID(), spare);

        approve(move, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("I002"));

        assertThat(data.status(move)).isEqualTo("EXPIRED");
        verify(salesContract, never()).touchForAssignment(any());
    }

    @Test
    @DisplayName("투숙 중 객실 변경 승인: 옛 배정은 영업일에 끝, 새 배정에 제안 번호, 옛 호실은 청소 필요. 이어서 고장 처리도 적용")
    void move_inHouse_thenOutOfOrder() throws Exception {
        long id = inHouse();
        data.assignment(id, broken, "2026-12-03", "2026-12-07");
        UUID batch = UUID.randomUUID();
        long move = roomMove(id, 3, "IN_HOUSE", batch, spare);
        long outOfOrder = data.proposal(outOfOrderProposal(broken, "6501").batch(batch.toString()));

        approve(move, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPLIED"))
                .andExpect(jsonPath("$.data.applyResult")
                        .value(views.get(id).reservationNo() + " 예약을 6502호로 옮겼습니다"));
        approve(outOfOrder, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPLIED"));

        List<Map<String, Object>> assignments = jdbcTemplate.queryForList("""
                SELECT room_id, end_date::text AS end_date, ai_proposal_id FROM room_assignment
                WHERE reservation_id = ? AND released_at IS NULL ORDER BY start_date
                """, id);
        assertThat(assignments).hasSize(2);
        assertThat(assignments.getFirst()).containsEntry("room_id", broken).containsEntry("end_date", "2026-12-04");
        assertThat(assignments.getLast()).containsEntry("room_id", spare).containsEntry("end_date", "2026-12-07")
                .containsEntry("ai_proposal_id", move);
        assertThat(jdbcTemplate.queryForObject("SELECT hk_status FROM room WHERE id = ?", String.class, broken))
                .isEqualTo("DIRTY");
    }

    @Test
    @DisplayName("투숙 중 객실 변경: 고른 호실이 청소 전이면 I004, 제안은 PROPOSED로 남는다")
    void move_inHouseRoomNotReady_staysProposed() throws Exception {
        long id = inHouse();
        data.assignment(id, broken, "2026-12-03", "2026-12-07");
        long dirty = data.room("6504", STD, "DIRTY");
        long move = roomMove(id, 3, "IN_HOUSE", UUID.randomUUID(), dirty);

        approve(move, null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("I004"));

        assertThat(data.status(move)).isEqualTo("PROPOSED");
        verify(salesContract, never()).touchForAssignment(any());
    }

    private ResultActions approve(long proposalId, String body) throws Exception {
        var request = post("/api/proposals/{id}/approve", proposalId).session(admin);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request);
    }

    private long outOfOrder(long roomId, String roomNo) {
        return data.proposal(outOfOrderProposal(roomId, roomNo));
    }

    private Proposal outOfOrderProposal(long roomId, String roomNo) {
        return Proposal.of("OUT_OF_ORDER", "ROOM", roomId, null).source("AI-3")
                .expiresAt("2099-01-01T00:00:00+09:00")
                .payload("""
                        {"requestedBy": %d, "roomId": %d, "roomNo": "%s", "roomTypeCode": "STD",
                         "startDate": "2026-12-05", "endDate": "2026-12-06", "outReason": "누수",
                         "affectedReservations": []}
                        """.formatted(adminId, roomId, roomNo));
    }

    private long roomMove(long reservation, int version, String reservationStatus, UUID batch, long toRoomId) {
        ReservationView view = views.get(reservation);
        return data.proposal(Proposal.of("ROOM_MOVE", "RESERVATION", reservation, version).source("AI-3")
                .batch(batch.toString())
                .expiresAt("2099-01-01T00:00:00+09:00")
                .payload("""
                        {"requestedBy": %d, "reservationId": %d, "reservationNo": "%s", "guestId": %d,
                         "reservationStatus": "%s", "fromRoomId": %d, "fromRoomNo": "6501",
                         "moveDate": "2026-12-05", "checkOutDate": "2026-12-07", "cause": "OUT_OF_ORDER",
                         "rooms": [{"rank": 1, "roomId": %d, "roomNo": "6502", "roomTypeCode": "STD",
                                    "upgrade": false}]}
                        """.formatted(adminId, reservation, view.reservationNo(), guestId, reservationStatus,
                        broken, toRoomId)));
    }

    // 도착일은 영업일 다음 날(12/5)
    private long reservation() {
        long id = data.reservation(guestId, STD, "2026-12-05", "2026-12-07");
        views.put(id, ProposalTestData.view(id, guestId, STD, "2026-12-05", "2026-12-07", 3));
        return id;
    }

    private long inHouse() {
        long id = data.reservation(guestId, STD, "2026-12-03", "2026-12-07");
        jdbcTemplate.update("UPDATE reservation SET status = 'IN_HOUSE' WHERE id = ?", id);
        ReservationView v = ProposalTestData.view(id, guestId, STD, "2026-12-03", "2026-12-07", 3);
        views.put(id, new ReservationView(v.reservationId(), v.reservationNo(), "IN_HOUSE", v.source(),
                v.otaReservationNo(), v.guestId(), v.bookedGuestName(), v.bookedRoomTypeId(), v.roomTypeId(),
                v.ratePlanCode(), v.checkInDate(), v.checkOutDate(), v.adults(), v.children(), v.specialRequest(),
                v.eta(), v.cancelPolicy(), v.totalAmount(), v.version()));
        return id;
    }

    private ReservationSummary bump(long reservation, long roomTypeId) {
        ReservationView v = views.get(reservation);
        ReservationView bumped = new ReservationView(v.reservationId(), v.reservationNo(), v.status(), v.source(),
                v.otaReservationNo(), v.guestId(), v.bookedGuestName(), v.bookedRoomTypeId(), roomTypeId,
                v.ratePlanCode(), v.checkInDate(), v.checkOutDate(), v.adults(), v.children(), v.specialRequest(),
                v.eta(), v.cancelPolicy(), v.totalAmount(), v.version() + 1);
        views.put(reservation, bumped);
        return new ReservationSummary(v.reservationId(), v.reservationNo(), v.status(), v.guestId(),
                v.bookedRoomTypeId(), roomTypeId, v.checkInDate(), v.checkOutDate(), bumped.version());
    }

    private String applyResult(long proposalId) {
        return jdbcTemplate.queryForObject("SELECT apply_result FROM ai_proposal WHERE id = ?", String.class,
                proposalId);
    }

    private int outOfOrderCount(long roomId) {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM room_out_of_order WHERE room_id = ?",
                Integer.class, roomId);
    }
}
