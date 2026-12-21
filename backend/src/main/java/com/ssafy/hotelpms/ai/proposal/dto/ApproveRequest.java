package com.ssafy.hotelpms.ai.proposal.dto;

public record ApproveRequest(Long roomId, Long assigneeId) {

    public static final ApproveRequest EMPTY = new ApproveRequest(null, null);
}
