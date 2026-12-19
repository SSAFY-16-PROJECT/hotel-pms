package com.ssafy.hotelpms.ai.proposal.applier;

import com.ssafy.hotelpms.ai.exception.AiErrorCode;
import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalKind;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalPayload;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.exception.ErrorCode;
import com.ssafy.hotelpms.contract.proposal.ProposalApplier;
import com.ssafy.hotelpms.operations.assignment.domain.TypeChange;
import com.ssafy.hotelpms.operations.assignment.dto.AssignRoomCommand;
import com.ssafy.hotelpms.operations.assignment.dto.AssignRoomResponse;
import com.ssafy.hotelpms.operations.assignment.service.RoomAssignmentService;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

// ROOM_ASSIGN 적용(계약 ⑨): 운영 배정 기능(OP-07과 같은 서비스). 상위 타입이면 그 안에서 계약 ② upgrade
@Component
@RequiredArgsConstructor
public class RoomAssignApplier implements ProposalApplier {

    // 승인할 호실 문제: 단건 승인은 롤백 후 PROPOSED로 두어 다른 호실을 고르게 함(AP-06)
    private static final Set<ErrorCode> NOT_ELIGIBLE = Set.of(OperationsErrorCode.ROOM_OUT_OF_ORDER,
            OperationsErrorCode.LOWER_ROOM_TYPE, OperationsErrorCode.OVER_MAX_OCCUPANCY,
            OperationsErrorCode.ASSIGN_ROOM_INACTIVE);

    private final RoomAssignmentService roomAssignmentService;
    private final AiProposalRepository aiProposalRepository;
    private final RoomRepository roomRepository;
    private final JsonMapper jsonMapper;

    @Override
    public String kind() {
        return ProposalKind.ROOM_ASSIGN.name();
    }

    @Override
    public String apply(ApprovedProposal approved) {
        ProposalPayload payload = ProposalPayload.of(jsonMapper.readTree(approved.payloadJson()));
        AiProposal proposal = aiProposalRepository.findById(approved.proposalId())
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        long roomId = roomId(payload);
        String roomNo = roomRepository.findById(roomId).map(Room::getRoomNo).orElse(null);
        AssignRoomResponse response;
        try {
            // 제안 때 버전을 기대값으로: 그사이 바뀌면 C004 → 승인 서비스가 만료로 처리
            response = roomAssignmentService.assign(new AssignRoomCommand(proposal.getTargetId(), roomId,
                    proposal.getTargetVersion(), approved.approvedBy(), approved.proposalId(),
                    "제안 #" + approved.proposalId()));
        } catch (CustomException e) {
            throw translate(e, roomNo);
        }
        String result = response.assignment().roomNo() + "호를 배정했습니다";
        return response.typeChange() == TypeChange.UPGRADE
                ? result + "(" + response.roomTypeCode() + " 무상 업그레이드)"
                : result;
    }

    // 고친 호실(approved_payload.roomId)이 1위 후보보다 앞
    private static long roomId(ProposalPayload payload) {
        Long approvedRoomId = payload.longValue("roomId");
        if (approvedRoomId != null) {
            return approvedRoomId;
        }
        List<ProposalPayload> rooms = payload.list("rooms");
        Long firstRoomId = rooms.isEmpty() ? null : rooms.getFirst().longValue("roomId");
        if (firstRoomId == null) {
            throw new CustomException(AiErrorCode.APPLY_FAILED, "적용하지 못했습니다. 제안에 호실이 없습니다.");
        }
        return firstRoomId;
    }

    private static CustomException translate(CustomException e, String roomNo) {
        ErrorCode code = e.getErrorCode();
        String room = roomNo == null ? "그 호실" : roomNo + "호";
        if (code == OperationsErrorCode.ROOM_ALREADY_ASSIGNED) {
            return new CustomException(AiErrorCode.ROOM_TAKEN,
                    (roomNo == null ? "그 호실이" : room + "가") + " 그사이 배정되었습니다. 다른 호실을 고르십시오.");
        }
        if (NOT_ELIGIBLE.contains(code) || (code == CommonErrorCode.NOT_FOUND && roomNo == null)) {
            return new CustomException(AiErrorCode.ROOM_NOT_ELIGIBLE,
                    room + "에는 배정할 수 없습니다. 다른 호실을 고르십시오.");
        }
        return e;
    }
}
