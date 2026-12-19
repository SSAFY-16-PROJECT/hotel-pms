package com.ssafy.hotelpms.ai.proposal.dto;

// AP-06. 비거나 원래 제안과 같으면 고치지 않은 승인
public record ApproveRequest(Long roomId, Long assigneeId) {

    public static final ApproveRequest EMPTY = new ApproveRequest(null, null);
}
