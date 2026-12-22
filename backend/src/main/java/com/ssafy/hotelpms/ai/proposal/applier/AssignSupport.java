package com.ssafy.hotelpms.ai.proposal.applier;

import com.ssafy.hotelpms.ai.exception.AiErrorCode;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalPayload;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.exception.ErrorCode;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import java.util.List;
import java.util.Set;

final class AssignSupport {

    private static final Set<ErrorCode> NOT_ELIGIBLE = Set.of(OperationsErrorCode.ROOM_OUT_OF_ORDER,
            OperationsErrorCode.LOWER_ROOM_TYPE, OperationsErrorCode.OVER_MAX_OCCUPANCY,
            OperationsErrorCode.ASSIGN_ROOM_INACTIVE, OperationsErrorCode.MOVE_ROOM_NOT_READY);

    private AssignSupport() {
    }

    // 고쳐서 승인한 호실, 없으면 1순위
    static long roomId(ProposalPayload payload) {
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

    // 호실 값 문제(I003·I004)로 바꾸면 승인 서비스가 PROPOSED로 남겨 다른 호실을 고르게 함
    static CustomException translate(CustomException e, String roomNo) {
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
