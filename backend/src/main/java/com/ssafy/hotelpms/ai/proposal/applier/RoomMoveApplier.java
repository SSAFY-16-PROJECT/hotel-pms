package com.ssafy.hotelpms.ai.proposal.applier;

import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalKind;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalPayload;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.proposal.ProposalApplier;
import com.ssafy.hotelpms.operations.assignment.domain.TypeChange;
import com.ssafy.hotelpms.operations.assignment.dto.AssignRoomCommand;
import com.ssafy.hotelpms.operations.assignment.dto.AssignRoomResponse;
import com.ssafy.hotelpms.operations.assignment.dto.ChangeRoomCommand;
import com.ssafy.hotelpms.operations.assignment.dto.ChangeRoomResponse;
import com.ssafy.hotelpms.operations.assignment.service.RoomAssignmentService;
import com.ssafy.hotelpms.operations.assignment.service.RoomChangeService;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class RoomMoveApplier implements ProposalApplier {

    private static final String IN_HOUSE = "IN_HOUSE";

    private final RoomAssignmentService roomAssignmentService;
    private final RoomChangeService roomChangeService;
    private final AiProposalRepository aiProposalRepository;
    private final RoomRepository roomRepository;
    private final JsonMapper jsonMapper;

    @Override
    public String kind() {
        return ProposalKind.ROOM_MOVE.name();
    }

    @Override
    public String apply(ApprovedProposal approved) {
        ProposalPayload payload = ProposalPayload.of(jsonMapper.readTree(approved.payloadJson()));
        AiProposal proposal = aiProposalRepository.findById(approved.proposalId())
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        long roomId = AssignSupport.roomId(payload);
        String roomNo = roomRepository.findById(roomId).map(Room::getRoomNo).orElse(null);
        try {
            return IN_HOUSE.equals(payload.text("reservationStatus"))
                    ? changeRoom(approved, proposal, payload, roomId)
                    : assignRoom(approved, proposal, payload, roomId);
        } catch (CustomException e) {
            throw AssignSupport.translate(e, roomNo);
        }
    }

    private String changeRoom(ApprovedProposal approved, AiProposal proposal, ProposalPayload payload, long roomId) {
        ChangeRoomResponse response = roomChangeService.change(new ChangeRoomCommand(proposal.getTargetId(), roomId,
                proposal.getTargetVersion(), approved.approvedBy(), approved.proposalId(), reasonOf(approved)));
        return resultOf(payload, response.newAssignment().roomNo(), response.typeChange(), response.roomTypeCode());
    }

    private String assignRoom(ApprovedProposal approved, AiProposal proposal, ProposalPayload payload, long roomId) {
        AssignRoomResponse response = roomAssignmentService.assign(new AssignRoomCommand(proposal.getTargetId(),
                roomId, proposal.getTargetVersion(), approved.approvedBy(), approved.proposalId(),
                reasonOf(approved)));
        return resultOf(payload, response.assignment().roomNo(), response.typeChange(), response.roomTypeCode());
    }

    private static String reasonOf(ApprovedProposal approved) {
        return "제안 #" + approved.proposalId();
    }

    private static String resultOf(ProposalPayload payload, String roomNo, TypeChange typeChange,
            String roomTypeCode) {
        String result = "%s 예약을 %s호로 옮겼습니다".formatted(payload.text("reservationNo"), roomNo);
        return typeChange == TypeChange.UPGRADE ? result + "(" + roomTypeCode + " 무상 업그레이드)" : result;
    }
}
