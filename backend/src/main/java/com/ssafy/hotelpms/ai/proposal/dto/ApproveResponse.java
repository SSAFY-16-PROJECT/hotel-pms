package com.ssafy.hotelpms.ai.proposal.dto;

// AP-06. nextProposalId는 같은 종류의 다음 PROPOSED(화면 순서), 없으면 null
public record ApproveResponse(long id, String status, boolean modified, String applyResult, Long nextProposalId) {
}
