package com.ssafy.hotelpms.ai.assistant.tool;

import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.service.AssistantProposalService;
import com.ssafy.hotelpms.ai.assistant.service.AssistantProposalService.OutOfOrderProposals;
import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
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
    private final AiProposalRepository aiProposalRepository;
    private final SalesQueryContract salesQueryContract;
    private final RoomRepository roomRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;

    @Tool(description = """
            호실 고장 처리(판매 중지)를 제안으로 승인함에 올린다. 바로 바꾸지 않는다. \
            그 기간에 배정된 예약이 있으면 객실 변경 제안을 함께 올린다. 호실 번호나 기간을 모르면 부르지 말고 되묻는다""")
    public OutOfOrderResult proposeOutOfOrder(
            @ToolParam(description = "호실 번호(예: 903)") String roomNo,
            @ToolParam(description = "고장 시작일 yyyy-MM-dd. 오늘 영업일 이후") String startDate,
            @ToolParam(description = "고장 마지막 날 yyyy-MM-dd(포함). \"내일까지\"면 내일") String endDate,
            @ToolParam(description = "사유(예: 에어컨 고장), 200자 이내") String reason,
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
            예약을 다른 호실로 옮기는 객실 변경을 제안으로 승인함에 올린다. 바로 바꾸지 않는다. \
            예약번호나 그 손님이 오늘 밤 묵는 호실 번호 중 하나로 찾는다. 옮길 호실을 비우면 준비된 같은 타입 호실을 고른다""")
    public RoomMoveResult proposeRoomMove(
            @ToolParam(required = false, description = "예약번호(예: R261218-0003)") String reservationNo,
            @ToolParam(required = false, description = "손님이 지금 묵는 호실 번호(예: 803)") String roomNo,
            @ToolParam(required = false, description = "옮길 호실 번호. 비우면 알아서 고름") String toRoomNo,
            ToolContext context) {
        AssistantTurn turn = ToolSupport.turn(context);
        long reservationId = reservationId(reservationNo, roomNo, turn.getBusinessDate());
        long proposalId = assistantProposalService.proposeRoomMove(turn, reservationId, roomNoOrNull(toRoomNo));
        return new RoomMoveResult(proposalId);
    }

    @Tool(description = """
            오늘 영업일 도착 예약 중 호실이 정해지지 않은 예약에 객실 배정 제안을 만들어 승인함에 올린다. \
            바로 배정하지 않는다. 미배정 도착이 없으면 만들지 않는다""")
    public RoomAssignResult proposeRoomAssignments(ToolContext context) {
        AssistantTurn turn = ToolSupport.turn(context);
        RoomAssignRunResponse response = roomAutoAssignService.propose(turn.getUserId());
        aiProposalRepository.findByBatchIdOrderByIdAsc(response.batchId()).stream()
                .map(AiProposal::getId)
                .forEach(turn::addProposal);
        return new RoomAssignResult(response.createdCount(), response.upgradeCount(),
                response.unassignable().size());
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
}
