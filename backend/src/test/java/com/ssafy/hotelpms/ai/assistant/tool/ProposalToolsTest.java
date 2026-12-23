package com.ssafy.hotelpms.ai.assistant.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.service.AssistantProposalService;
import com.ssafy.hotelpms.ai.assistant.service.AssistantProposalService.OutOfOrderProposals;
import com.ssafy.hotelpms.ai.exception.AiErrorCode;
import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.hkassign.dto.HkAssignRunResponse;
import com.ssafy.hotelpms.ai.proposal.hkassign.service.HkAutoAssignService;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.ai.proposal.roomassign.dto.RoomAssignRunResponse;
import com.ssafy.hotelpms.ai.proposal.roomassign.service.RoomAutoAssignService;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.query.SalesQueryContract;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationItem;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationPage;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

class ProposalToolsTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-21");

    AssistantProposalService assistantProposalService;
    RoomAutoAssignService roomAutoAssignService;
    HkAutoAssignService hkAutoAssignService;
    AiProposalRepository aiProposalRepository;
    SalesQueryContract salesQueryContract;
    RoomRepository roomRepository;
    RoomAssignmentRepository roomAssignmentRepository;
    ProposalTools tools;
    AssistantTurn turn;
    ToolContext context;
    Room room;

    @BeforeEach
    void setUp() {
        assistantProposalService = mock(AssistantProposalService.class);
        roomAutoAssignService = mock(RoomAutoAssignService.class);
        hkAutoAssignService = mock(HkAutoAssignService.class);
        aiProposalRepository = mock(AiProposalRepository.class);
        salesQueryContract = mock(SalesQueryContract.class);
        roomRepository = mock(RoomRepository.class);
        roomAssignmentRepository = mock(RoomAssignmentRepository.class);
        tools = new ProposalTools(assistantProposalService, roomAutoAssignService, hkAutoAssignService,
                aiProposalRepository, salesQueryContract, roomRepository, roomAssignmentRepository);
        turn = new AssistantTurn(7L, TODAY, UUID.randomUUID());
        context = new ToolContext(Map.of(AssistantTurn.KEY, turn));
        room = mock(Room.class);
        when(room.getId()).thenReturn(90L);
        when(room.getRoomNo()).thenReturn("903");
        when(roomRepository.findByRoomNo("903")).thenReturn(Optional.of(room));
    }

    @Test
    @DisplayName("고장 처리: \"903호\"도 찾고, 날짜·사유를 검사해 저장 서비스에 넘긴다")
    void proposesOutOfOrder() {
        when(assistantProposalService.proposeOutOfOrder(turn, room, TODAY, TODAY.plusDays(1), "에어컨 고장"))
                .thenReturn(new OutOfOrderProposals(11L, List.of(12L), List.of()));

        ProposalTools.OutOfOrderResult result = tools.proposeOutOfOrder("903호", "2026-12-21", "2026-12-22",
                " 에어컨 고장 ", context);

        assertThat(result.outOfOrderProposalId()).isEqualTo(11L);
        assertThat(result.roomMoveProposalIds()).containsExactly(12L);
    }

    @Test
    @DisplayName("고장 처리 입력이 틀리면 저장하지 않고 고칠 문장을 돌려준다")
    void rejectsOutOfOrderInput() {
        when(roomRepository.findByRoomNo("1105")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> tools.proposeOutOfOrder("1105", "2026-12-21", "2026-12-22", "누수", context))
                .isInstanceOf(ToolInputException.class).hasMessage("1105호를 찾을 수 없습니다.");
        assertThatThrownBy(() -> tools.proposeOutOfOrder(" ", "2026-12-21", "2026-12-22", "누수", context))
                .isInstanceOf(ToolInputException.class).hasMessage("호실 번호를 주십시오.");
        assertThatThrownBy(() -> tools.proposeOutOfOrder("903", "2026-12-20", "2026-12-22", "누수", context))
                .isInstanceOf(ToolInputException.class).hasMessage("시작일은 오늘 영업일(2026-12-21) 이후여야 합니다.");
        assertThatThrownBy(() -> tools.proposeOutOfOrder("903", "2026-12-22", "2026-12-21", "누수", context))
                .isInstanceOf(ToolInputException.class).hasMessage("마지막 날은 시작일 이후여야 합니다.");
        assertThatThrownBy(() -> tools.proposeOutOfOrder("903", "2026-12-21", "2026-12-21", " ", context))
                .isInstanceOf(ToolInputException.class).hasMessage("고장 사유를 주십시오.");
        assertThatThrownBy(() -> tools.proposeOutOfOrder("903", "2026-12-21", "2026-12-21", "가".repeat(201),
                context)).isInstanceOf(ToolInputException.class).hasMessage("사유는 200자 이내로 주십시오.");
        verify(assistantProposalService, never()).proposeOutOfOrder(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("객실 변경: 예약번호는 ⑧로, 호실 번호는 오늘 밤 그 호실을 덮는 배정으로 예약을 찾는다")
    void findsReservationForRoomMove() {
        when(salesQueryContract.searchReservations(any())).thenReturn(new ReservationPage(1, List.of(
                new ReservationItem(55L, "R261218-0003", 1L, "STD", TODAY, TODAY.plusDays(1), "IN_HOUSE", "FRONT",
                        0L))));
        RoomAssignment assignment = mock(RoomAssignment.class);
        when(assignment.getReservationId()).thenReturn(66L);
        when(roomAssignmentRepository.findOverlappingOutOfOrder(90L, TODAY, TODAY)).thenReturn(List.of(assignment));
        when(assistantProposalService.proposeRoomMove(eq(turn), anyLong(), any())).thenReturn(1L);

        tools.proposeRoomMove("R261218-0003", null, "905호", context);
        tools.proposeRoomMove(null, "903", null, context);

        verify(assistantProposalService).proposeRoomMove(turn, 55L, "905");
        verify(assistantProposalService).proposeRoomMove(turn, 66L, null);
    }

    @Test
    @DisplayName("객실 변경 대상을 찾지 못하면 이유를 돌려준다")
    void rejectsRoomMoveTarget() {
        when(salesQueryContract.searchReservations(any())).thenReturn(new ReservationPage(0, List.of()));
        when(roomAssignmentRepository.findOverlappingOutOfOrder(90L, TODAY, TODAY)).thenReturn(List.of());

        assertThatThrownBy(() -> tools.proposeRoomMove("R000000-0000", null, null, context))
                .isInstanceOf(ToolInputException.class).hasMessage("예약 R000000-0000를 찾을 수 없습니다.");
        assertThatThrownBy(() -> tools.proposeRoomMove(null, "903", null, context))
                .isInstanceOf(ToolInputException.class)
                .hasMessage("903호에 오늘 묵는 손님이 없습니다. 예약번호로 알려 주십시오.");
        assertThatThrownBy(() -> tools.proposeRoomMove(null, null, null, context))
                .isInstanceOf(ToolInputException.class).hasMessage("예약번호나 손님이 지금 묵는 호실 번호를 주십시오.");
    }

    @Test
    @DisplayName("자동 배정: 그 실행의 묶음에서 만든 제안 번호를 결과 모음에 넣는다. 미배정 도착이 없으면 I008")
    void proposesRoomAssignments() {
        UUID batchId = UUID.randomUUID();
        when(roomAutoAssignService.propose(7L)).thenReturn(new RoomAssignRunResponse(batchId, TODAY, 2, 1, 0,
                List.of(), true));
        AiProposal first = mock(AiProposal.class);
        AiProposal second = mock(AiProposal.class);
        when(first.getId()).thenReturn(31L);
        when(second.getId()).thenReturn(32L);
        when(aiProposalRepository.findByBatchIdOrderByIdAsc(batchId)).thenReturn(List.of(first, second));

        ProposalTools.RoomAssignResult result = tools.proposeRoomAssignments(context);

        assertThat(result.createdCount()).isEqualTo(2);
        assertThat(result.upgradeCount()).isEqualTo(1);
        assertThat(turn.getProposalIds()).containsExactly(31L, 32L);

        when(roomAutoAssignService.propose(7L)).thenThrow(new CustomException(AiErrorCode.NO_UNASSIGNED_ARRIVALS));
        assertThatThrownBy(() -> tools.proposeRoomAssignments(context)).hasMessage("미배정 도착 예약이 없습니다.");
    }

    @Test
    @DisplayName("청소 배정: 만든 제안 번호를 결과 모음에 넣는다. 미배정 작업이 없으면 I009")
    void proposesHousekeepingAssignments() {
        UUID batchId = UUID.randomUUID();
        when(hkAutoAssignService.propose(7L)).thenReturn(new HkAssignRunResponse(batchId, TODAY, 2, 1, 0, true));
        AiProposal first = mock(AiProposal.class);
        AiProposal second = mock(AiProposal.class);
        when(first.getId()).thenReturn(41L);
        when(second.getId()).thenReturn(42L);
        when(aiProposalRepository.findByBatchIdOrderByIdAsc(batchId)).thenReturn(List.of(first, second));

        assertThat(tools.proposeHousekeepingAssignments(context))
                .isEqualTo(new ProposalTools.HousekeepingAssignResult(2, 1));
        assertThat(turn.getProposalIds()).containsExactly(41L, 42L);

        when(hkAutoAssignService.propose(7L)).thenThrow(new CustomException(AiErrorCode.NO_UNASSIGNED_HK_TASKS));
        assertThatThrownBy(() -> tools.proposeHousekeepingAssignments(context))
                .hasMessage("오늘 미배정 청소 작업이 없습니다.");
    }
}
