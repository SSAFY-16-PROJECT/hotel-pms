package com.ssafy.hotelpms.ai.assistant.tool;

import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.service.AssistantProposalService;
import com.ssafy.hotelpms.ai.assistant.service.AssistantProposalService.OutOfOrderProposals;
import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.hkassign.dto.HkAssignRunResponse;
import com.ssafy.hotelpms.ai.proposal.hkassign.service.HkAutoAssignService;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.ai.proposal.roomassign.dto.RoomAssignRunResponse;
import com.ssafy.hotelpms.ai.proposal.roomassign.service.RoomAutoAssignService;
import com.ssafy.hotelpms.contract.query.SalesQueryContract;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationItem;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationSearch;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ProposalTools {

    private static final int MAX_REASON = 200;

    private final AssistantProposalService assistantProposalService;
    private final RoomAutoAssignService roomAutoAssignService;
    private final HkAutoAssignService hkAutoAssignService;
    private final AiProposalRepository aiProposalRepository;
    private final SalesQueryContract salesQueryContract;
    private final RoomRepository roomRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;

    @Tool(description = """
            호실 고장 처리(판매 중지)를 승인함에 제안한다. 그 기간에 배정된 예약의 객실 변경도 함께 제안한다. \
            호실이나 마지막 날을 말하지 않으면 부르지 말고 되묻는다""")
    public OutOfOrderResult proposeOutOfOrder(
            @ToolParam(description = "호실 번호(예: 903)") String roomNo,
            @ToolParam(description = "고장 첫날 yyyy-MM-dd. 시작일을 말하지 않으면 오늘") String startDate,
            @ToolParam(description = "고장 마지막 날 yyyy-MM-dd(포함)") String endDate,
            @ToolParam(description = "사유, 200자 이내") String reason,
            ToolContext context) {
        AssistantTurn turn = ToolSupport.turn(context);
        Room room = room(roomNo);
        LocalDate start = ToolSupport.date(startDate);
        LocalDate end = ToolSupport.date(endDate);
        if (start.isBefore(turn.getBusinessDate())) {
            throw new ToolInputException("시작일은 오늘 영업일(%s) 이후여야 합니다.".formatted(turn.getBusinessDate()));
        }
        if (end.isBefore(start)) {
            throw new ToolInputException("마지막 날은 시작일 이후여야 합니다.");
        }
        if (reason == null || reason.isBlank()) {
            throw new ToolInputException("고장 사유를 주십시오.");
        }
        if (reason.strip().length() > MAX_REASON) {
            throw new ToolInputException("사유는 200자 이내로 주십시오.");
        }

        OutOfOrderProposals proposals = assistantProposalService.proposeOutOfOrder(turn, room, start, end,
                reason.strip());
        return new OutOfOrderResult(proposals.outOfOrderProposalId(), proposals.roomMoveProposalIds(),
                proposals.unmovableReservationNos());
    }

    @Tool(description = """
            예약을 다른 호실로 옮기는 객실 변경을 승인함에 제안한다. \
            예약번호나 손님이 오늘 밤 묵는 호실 번호 중 하나가 필요하다""")
    public RoomMoveResult proposeRoomMove(
            @ToolParam(required = false, description = "예약번호") String reservationNo,
            @ToolParam(required = false, description = "손님이 지금 묵는 호실 번호") String roomNo,
            @ToolParam(required = false, description = "옮길 호실 번호. 비우면 같은 타입에서 고름") String toRoomNo,
            ToolContext context) {
        AssistantTurn turn = ToolSupport.turn(context);
        long reservationId = reservationId(reservationNo, roomNo, turn.getBusinessDate());
        long proposalId = assistantProposalService.proposeRoomMove(turn, reservationId, roomNoOrNull(toRoomNo));
        return new RoomMoveResult(proposalId);
    }

    @Tool(description = "오늘 도착 예약 중 미배정 예약의 객실 배정을 승인함에 제안한다")
    public RoomAssignResult proposeRoomAssignments(ToolContext context) {
        AssistantTurn turn = ToolSupport.turn(context);
        RoomAssignRunResponse response = roomAutoAssignService.propose(turn.getUserId());
        addProposals(turn, response.batchId());
        return new RoomAssignResult(response.createdCount(), response.upgradeCount(),
                response.unassignable().size());
    }

    @Tool(description = "오늘 담당자가 없는 청소 작업의 담당자와 순서를 승인함에 제안한다")
    public HousekeepingAssignResult proposeHousekeepingAssignments(ToolContext context) {
        AssistantTurn turn = ToolSupport.turn(context);
        HkAssignRunResponse response = hkAutoAssignService.propose(turn.getUserId());
        addProposals(turn, response.batchId());
        return new HousekeepingAssignResult(response.createdCount(), response.assigneeCount());
    }

    private void addProposals(AssistantTurn turn, UUID batchId) {
        aiProposalRepository.findByBatchIdOrderByIdAsc(batchId).stream()
                .map(AiProposal::getId)
                .forEach(turn::addProposal);
    }

    private Room room(String roomNo) {
        String number = roomNoOrNull(roomNo);
        if (number == null) {
            throw new ToolInputException("호실 번호를 주십시오.");
        }
        return roomRepository.findByRoomNo(number)
                .orElseThrow(() -> new ToolInputException("%s호를 찾을 수 없습니다.".formatted(number)));
    }

    private long reservationId(String reservationNo, String roomNo, LocalDate businessDate) {
        if (reservationNo != null && !reservationNo.isBlank()) {
            String number = reservationNo.strip();
            List<ReservationItem> items = salesQueryContract.searchReservations(
                    new ReservationSearch(null, null, List.of(), null, null, null, number)).items();
            if (items.isEmpty()) {
                throw new ToolInputException("예약 %s를 찾을 수 없습니다.".formatted(number));
            }
            return items.getFirst().reservationId();
        }
        if (roomNoOrNull(roomNo) == null) {
            throw new ToolInputException("예약번호나 손님이 지금 묵는 호실 번호를 주십시오.");
        }
        Room room = room(roomNo);
        return roomAssignmentRepository.findOverlappingOutOfOrder(room.getId(), businessDate, businessDate).stream()
                .findFirst()
                .map(RoomAssignment::getReservationId)
                .orElseThrow(() -> new ToolInputException(
                        "%s호에 오늘 묵는 손님이 없습니다. 예약번호로 알려 주십시오.".formatted(room.getRoomNo())));
    }

    private static String roomNoOrNull(String roomNo) {
        if (roomNo == null || roomNo.isBlank()) {
            return null;
        }
        String number = roomNo.strip();
        return number.endsWith("호") ? number.substring(0, number.length() - 1).strip() : number;
    }

    public record OutOfOrderResult(long outOfOrderProposalId, List<Long> roomMoveProposalIds,
            List<String> unmovableReservationNos) {
    }

    public record RoomMoveResult(long proposalId) {
    }

    public record RoomAssignResult(int createdCount, int upgradeCount, int unassignableCount) {
    }

    public record HousekeepingAssignResult(int createdCount, int assigneeCount) {
    }
}
