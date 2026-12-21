package com.ssafy.hotelpms.ai.proposal.dto;

public record ApproveResponse(long id, String status, boolean modified, String applyResult, Long nextProposalId) {
}
