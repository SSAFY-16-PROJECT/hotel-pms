package com.ssafy.hotelpms.ai.assistant.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.service.AssistantProposalService.OutOfOrderProposals;
import com.ssafy.hotelpms.ai.assistant.tool.ToolInputException;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse.CandidateReservation;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse.CandidateRoom;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse.SameTypeGroup;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse.UpperTypeGroup;
import com.ssafy.hotelpms.operations.assignment.domain.CandidateMode;
import com.ssafy.hotelpms.operations.assignment.service.RoomCandidateService;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.dto.AssignedReservation;
import com.ssafy.hotelpms.operations.room.dto.OutOfOrderImpactResponse;
import com.ssafy.hotelpms.operations.room.dto.OutOfOrderImpactResponse.ImpactDay;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import com.ssafy.hotelpms.operations.room.service.RoomOutOfOrderService;
import com.ssafy.hotelpms.sales.SalesContractService;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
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
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class AssistantProposalServiceTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-04");

    @Autowired
    AssistantProposalService service;

    @Autowired
    RoomRepository roomRepository;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @MockitoBean
    RoomOutOfOrderService roomOutOfOrderService;

    @MockitoBean
    RoomCandidateService roomCandidateService;

    @MockitoSpyBean
    SalesContractService salesContract;

    JsonMapper jsonMapper = JsonMapper.builder().build();
    Map<Long, ReservationView> views;
    AssistantTurn turn;
    long adminId;
    Room broken;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("""
                INSERT INTO hotel_setting (id, hotel_code, name, current_business_date,
                                           check_in_time, check_out_time, night_audit_time, version)
                VALUES (1, 'HSD', '호텔 싸피', DATE '2026-12-04', '15:00', '11:00', '02:00', 0)
                ON CONFLICT (id) DO UPDATE SET current_business_date = DATE '2026-12-04'
                """);
        jdbcTemplate.update("""
                INSERT INTO room_type (id, code, rank, name_ko, name_en, base_occupancy, max_occupancy, on_sale)
                VALUES (1, 'STD', 1, '스탠다드', 'Standard', 2, 3, true), (4, 'STE', 4, '스위트', 'Suite', 2, 4, true)
                ON CONFLICT DO NOTHING
                """);
        jdbcTemplate.update("UPDATE room_assignment SET ai_proposal_id = NULL WHERE ai_proposal_id IS NOT NULL");
        jdbcTemplate.update("UPDATE housekeeping_task SET ai_proposal_id = NULL WHERE ai_proposal_id IS NOT NULL");
        jdbcTemplate.update("DELETE FROM ai_proposal");
        jdbcTemplate.update("DELETE FROM room WHERE floor = 77");
        jdbcTemplate.update("""
                INSERT INTO app_user (login_id, password_hash, name, role, active)
                VALUES ('asst-proposer', 'unused', 'asst-proposer', 'ADMIN', true) ON CONFLICT (login_id) DO NOTHING
                """);
        adminId = jdbcTemplate.queryForObject("SELECT id FROM app_user WHERE login_id = 'asst-proposer'", Long.class);
        jdbcTemplate.update("""
                INSERT INTO room (room_no, floor, room_type_id, hk_status, features, active)
                VALUES ('7701', 77, 1, 'CLEAN', '{}', true)
                """);
        broken = roomRepository.findByRoomNo("7701").orElseThrow();
        turn = new AssistantTurn(adminId, TODAY, UUID.randomUUID());

        views = new ConcurrentHashMap<>();
        doAnswer(invocation -> ((Collection<?>) invocation.getArgument(0)).stream()
                .map(views::get)
                .filter(Objects::nonNull)
                .toList())
                .when(salesContract).findReservations(anyCollection());
    }

    @Test
    @DisplayName("배정이 없는 고장 처리: 호실 대상, 버전 없음, 2시간 기한, 영향 날짜와 감사 로그만 남기고 고장 등록은 하지 않는다")
    void outOfOrderWithoutAssignments() {
        impact();

        OutOfOrderProposals proposals = service.proposeOutOfOrder(turn, broken, TODAY, TODAY.plusDays(1), "에어컨 고장");

        Map<String, Object> row = proposal(proposals.outOfOrderProposalId());
        assertThat(row).containsEntry("kind", "OUT_OF_ORDER").containsEntry("target_type", "ROOM")
                .containsEntry("target_id", broken.getId()).containsEntry("status", "PROPOSED")
                .containsEntry("source_feature", "AI-3").containsEntry("batch_id", turn.getBatchId());
        assertThat(row.get("target_version")).isNull();
        assertThat(row.get("target_business_date").toString()).isEqualTo("2026-12-04");
        OffsetDateTime expiresAt = ((java.sql.Timestamp) row.get("expires_at")).toInstant()
                .atOffset(java.time.ZoneOffset.UTC);
        assertThat(Duration.between(OffsetDateTime.now(), expiresAt)).isBetween(Duration.ofMinutes(119),
                Duration.ofMinutes(121));
        assertThat((String) row.get("reason")).isEqualTo("7701호 에어컨 고장, 2026-12-04~2026-12-05 판매 중지");
        JsonNode payload = payload(proposals.outOfOrderProposalId());
        assertThat(payload.get("roomNo").asString()).isEqualTo("7701");
        assertThat(payload.get("endDate").asString()).isEqualTo("2026-12-05");
        assertThat(payload.get("inventoryImpact")).hasSize(2);
        assertThat(payload.get("affectedReservations")).isEmpty();
        assertThat(payload.get("requestedBy").asLong()).isEqualTo(adminId);
        assertThat(turn.getProposalIds()).containsExactly(proposals.outOfOrderProposalId());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM audit_log WHERE target_type = 'AI_PROPOSAL' AND target_id = ?
                  AND action = 'CREATE' AND actor_type = 'AI'
                """, Integer.class, proposals.outOfOrderProposalId())).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM room_out_of_order WHERE room_id = ?",
                Integer.class, broken.getId())).isZero();
        verify(roomOutOfOrderService, never()).register(anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("투숙객 둘: 객실 변경 제안을 같은 묶음으로 먼저 만들고, 1순위 호실이 겹치지 않으며, 고장 처리에 변경 제안 번호를 남긴다")
    void outOfOrderWithGuests() {
        impact(assigned(101L, "R-A", "IN_HOUSE"), assigned(102L, "R-B", "IN_HOUSE"));
        moveCandidates(101L, "IN_HOUSE", candidateRoom(201L, "7702"), candidateRoom(202L, "7703"));
        moveCandidates(102L, "IN_HOUSE", candidateRoom(201L, "7702"), candidateRoom(202L, "7703"));

        OutOfOrderProposals proposals = service.proposeOutOfOrder(turn, broken, TODAY, TODAY.plusDays(1), "에어컨 고장");

        assertThat(proposals.roomMoveProposalIds()).hasSize(2);
        JsonNode first = payload(proposals.roomMoveProposalIds().get(0));
        JsonNode second = payload(proposals.roomMoveProposalIds().get(1));
        assertThat(first.get("rooms").get(0).get("roomNo").asString()).isEqualTo("7702");
        assertThat(second.get("rooms").get(0).get("roomNo").asString()).isEqualTo("7703");
        assertThat(first.get("cause").asString()).isEqualTo("OUT_OF_ORDER");
        assertThat(first.get("guestId").asLong()).isEqualTo(9101L);
        assertThat(first.get("fromRoomNo").asString()).isEqualTo("7701");
        assertThat(first.get("moveDate").asString()).isEqualTo("2026-12-04");
        assertThat(first.toString()).doesNotContain("게스트");
        Map<String, Object> move = proposal(proposals.roomMoveProposalIds().getFirst());
        assertThat(move).containsEntry("kind", "ROOM_MOVE").containsEntry("target_type", "RESERVATION")
                .containsEntry("target_id", 101L).containsEntry("target_version", 3)
                .containsEntry("batch_id", turn.getBatchId());
        JsonNode outOfOrder = payload(proposals.outOfOrderProposalId());
        assertThat(outOfOrder.get("affectedReservations").get(0).get("roomMoveProposalId").asLong())
                .isEqualTo(proposals.roomMoveProposalIds().get(0));
        assertThat((String) proposal(proposals.outOfOrderProposalId()).get("reason"))
                .endsWith("객실 변경 2건을 먼저 승인하십시오");
        assertThat(turn.getProposalIds()).first().isEqualTo(proposals.outOfOrderProposalId());
    }

    @Test
    @DisplayName("옮길 호실이 없는 예약은 객실 변경 없이 영향 예약에만 남긴다")
    void outOfOrderWithUnmovableGuest() {
        impact(assigned(101L, "R-A", "IN_HOUSE"));
        moveCandidates(101L, "IN_HOUSE");

        OutOfOrderProposals proposals = service.proposeOutOfOrder(turn, broken, TODAY, TODAY, "누수");

        assertThat(proposals.roomMoveProposalIds()).isEmpty();
        assertThat(proposals.unmovableReservationNos()).containsExactly("R-A");
        assertThat(payload(proposals.outOfOrderProposalId()).get("affectedReservations").get(0)
                .get("roomMoveProposalId").isNull()).isTrue();
        assertThat((String) proposal(proposals.outOfOrderProposalId()).get("reason"))
                .endsWith("옮길 호실이 없는 예약 1건");
    }

    @Test
    @DisplayName("같은 호실을 다시 요청하면 옛 고장 처리 제안을 만료하고 새로 만든다")
    void replacesOpenOutOfOrder() {
        impact();
        long first = service.proposeOutOfOrder(turn, broken, TODAY, TODAY, "에어컨").outOfOrderProposalId();

        long second = service.proposeOutOfOrder(turn, broken, TODAY, TODAY.plusDays(2), "에어컨").outOfOrderProposalId();

        assertThat(proposal(first)).containsEntry("status", "EXPIRED");
        assertThat(proposal(second)).containsEntry("status", "PROPOSED");
    }

    @Test
    @DisplayName("객실 변경 요청: 원하는 호실을 1순위로, 후보가 아니면 후보를 알려 주며 막는다")
    void roomMoveWithWantedRoom() {
        moveCandidates(101L, "IN_HOUSE", candidateRoom(201L, "7702"), candidateRoom(202L, "7703"),
                candidateRoom(203L, "7704"), candidateRoom(204L, "7705"));

        long id = service.proposeRoomMove(turn, 101L, "7705");

        JsonNode payload = payload(id);
        assertThat(payload.get("rooms")).hasSize(3);
        assertThat(payload.get("rooms").get(0).get("roomNo").asString()).isEqualTo("7705");
        assertThat(payload.get("rooms").get(0).get("rank").asInt()).isEqualTo(1);
        assertThat(payload.get("cause").asString()).isEqualTo("REQUEST");
        assertThat((String) proposal(id).get("reason")).isEqualTo("7701호에서 7705호로 객실 변경 요청");
        assertThatThrownBy(() -> service.proposeRoomMove(turn, 101L, "7799"))
                .isInstanceOf(ToolInputException.class)
                .hasMessage("7799호로는 옮길 수 없습니다. 옮길 수 있는 호실: 7702, 7703, 7704");
    }

    @Test
    @DisplayName("같은 타입 후보가 없으면 상위 타입 후보를 업그레이드로 올린다")
    void roomMoveUpgrade() {
        when(roomCandidateService.findCandidates(101L)).thenReturn(candidates(101L, "CONFIRMED", List.of(),
                List.of(new UpperTypeGroup(4L, "STE", "스위트", 4, 1, List.of(candidateRoom(301L, "7710")), List.of()))));
        views.put(101L, view(101L, "CONFIRMED"));

        JsonNode payload = payload(service.proposeRoomMove(turn, 101L, null));

        assertThat(payload.get("rooms").get(0).get("upgrade").asBoolean()).isTrue();
        assertThat(payload.get("rooms").get(0).get("roomTypeCode").asString()).isEqualTo("STE");
        assertThat(payload.get("reservationStatus").asString()).isEqualTo("CONFIRMED");
    }

    @Test
    @DisplayName("객실을 바꿀 수 없는 예약은 이유를 알려 주며 막는다")
    void roomMoveRejected() {
        when(roomCandidateService.findCandidates(101L)).thenThrow(new CustomException(SalesErrorCode.INVALID_STATUS));
        when(roomCandidateService.findCandidates(102L)).thenReturn(new RoomCandidatesResponse(CandidateMode.ASSIGN,
                TODAY, TODAY.plusDays(1), reservation(102L, null), sameType(), List.of(), 0, 0));
        moveCandidates(103L, "IN_HOUSE");

        assertThatThrownBy(() -> service.proposeRoomMove(turn, 101L, null)).isInstanceOf(ToolInputException.class)
                .hasMessage("체크인 전이거나 투숙 중인 예약만 객실을 바꿀 수 있습니다.");
        assertThatThrownBy(() -> service.proposeRoomMove(turn, 102L, null)).isInstanceOf(ToolInputException.class)
                .hasMessage("호실이 배정되지 않은 예약입니다. 객실 배정을 쓰십시오.");
        assertThatThrownBy(() -> service.proposeRoomMove(turn, 103L, null)).isInstanceOf(ToolInputException.class)
                .hasMessage("옮길 수 있는 준비된 호실이 없습니다.");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ai_proposal", Integer.class)).isZero();
    }

    private void impact(AssignedReservation... assigned) {
        when(roomOutOfOrderService.findImpact(eq(broken.getId()), any(), any())).thenAnswer(invocation -> {
            LocalDate start = invocation.getArgument(1);
            LocalDate end = invocation.getArgument(2);
            List<ImpactDay> days = start.datesUntil(end.plusDays(1))
                    .map(date -> new ImpactDay(date, 40, 0, 30, 39, 0))
                    .toList();
            return new OutOfOrderImpactResponse(broken.getId(), "7701", 77, 1L, "STD", "스탠다드", start, end, days,
                    List.of(), List.of(assigned), assigned.length == 0);
        });
    }

    private static AssignedReservation assigned(long reservationId, String reservationNo, String status) {
        return new AssignedReservation(reservationId, reservationNo, "게스트", status, TODAY.minusDays(1),
                TODAY.plusDays(2), TODAY.minusDays(1), TODAY.plusDays(2));
    }

    private void moveCandidates(long reservationId, String status, CandidateRoom... rooms) {
        when(roomCandidateService.findCandidates(reservationId))
                .thenReturn(candidates(reservationId, status, List.of(rooms), List.of()));
        views.put(reservationId, view(reservationId, status));
    }

    private RoomCandidatesResponse candidates(long reservationId, String status, List<CandidateRoom> sameType,
            List<UpperTypeGroup> upperTypes) {
        CandidateMode mode = "IN_HOUSE".equals(status) ? CandidateMode.MOVE : CandidateMode.ASSIGN;
        return new RoomCandidatesResponse(mode, TODAY, TODAY.plusDays(2), reservation(reservationId, broken.getId()),
                new SameTypeGroup(1L, "STD", "스탠다드", sameType, List.of()), upperTypes, sameType.size(), 0);
    }

    private static SameTypeGroup sameType() {
        return new SameTypeGroup(1L, "STD", "스탠다드", List.of(), List.of());
    }

    private static CandidateReservation reservation(long reservationId, Long currentRoomId) {
        return new CandidateReservation(reservationId, "R-" + reservationId, "게스트", "STD", "STD", TODAY,
                TODAY.plusDays(2), 2, LocalTime.of(15, 0), null, 2, 0, null, currentRoomId,
                currentRoomId == null ? null : "7701", 3);
    }

    private static CandidateRoom candidateRoom(long roomId, String roomNo) {
        return new CandidateRoom(roomId, roomNo, 77, "CLEAN", true, List.of(), null, false, List.of());
    }

    private static ReservationView view(long reservationId, String status) {
        return new ReservationView(reservationId, "R-" + reservationId, status, "FRONT", null, 9000L + reservationId,
                "게스트", 1L, 1L, "FLEX", TODAY.minusDays(1), TODAY.plusDays(2), 2, 0, null, null, "FREE_CANCEL",
                300000L, 3);
    }

    private Map<String, Object> proposal(long id) {
        return jdbcTemplate.queryForMap("SELECT * FROM ai_proposal WHERE id = ?", id);
    }

    private JsonNode payload(long id) {
        return jsonMapper.readTree(jdbcTemplate.queryForObject("SELECT payload::text FROM ai_proposal WHERE id = ?",
                String.class, id));
    }
}
