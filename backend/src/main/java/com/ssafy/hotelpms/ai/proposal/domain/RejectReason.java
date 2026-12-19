package com.ssafy.hotelpms.ai.proposal.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

// AP-08 거절 사유(AI-P01)
@Getter
@RequiredArgsConstructor
public enum RejectReason {

    GUEST_REQUEST_MISMATCH("게스트 요청과 다름"),
    ROOM_STATUS("호실 상태 문제"),
    MANUAL_ASSIGN("다른 호실로 직접 배정"),
    OTHER("기타");

    private final String label;
}
