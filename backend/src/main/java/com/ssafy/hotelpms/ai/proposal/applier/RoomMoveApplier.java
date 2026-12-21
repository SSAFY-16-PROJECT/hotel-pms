package com.ssafy.hotelpms.ai.proposal.applier;

import com.ssafy.hotelpms.ai.exception.AiErrorCode;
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
import com.ssafy.hotelpms.operations.assignment.service.RoomAssignmentService;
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
        // TODO: #31
        if (IN_HOUSE.equals(payload.text("reservationStatus"))) {
            throw new CustomException(AiErrorCode.APPLY_FAILED,
                    "적용하지 못했습니다. 투숙 중 객실 변경은 프론트 화면에서 하십시오.");
        }
        AiProposal proposal = aiProposalRepository.findById(approved.proposalId())
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        long roomId = AssignSupport.roomId(payload);
        String roomNo = roomRepository.findById(roomId).map(Room::getRoomNo).orElse(null);
        AssignRoomResponse response;
        try {
            response = roomAssignmentService.assign(new AssignRoomCommand(proposal.getTargetId(), roomId,
                    proposal.getTargetVersion(), approved.approvedBy(), approved.proposalId(),
                    "제안 #" + approved.proposalId()));
        } catch (CustomException e) {
            throw AssignSupport.translate(e, roomNo);
        }
        String result = "%s 예약을 %s호로 옮겼습니다".formatted(payload.text("reservationNo"),
                response.assignment().roomNo());
        return response.typeChange() == TypeChange.UPGRADE
                ? result + "(" + response.roomTypeCode() + " 무상 업그레이드)"
                : result;
    }
}
