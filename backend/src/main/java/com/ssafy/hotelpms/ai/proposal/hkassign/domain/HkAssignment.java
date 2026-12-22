package com.ssafy.hotelpms.ai.proposal.hkassign.domain;

public record HkAssignment(CleaningJob job, long assigneeId, String assigneeName, int seq, int sameFloorCount) {
}
