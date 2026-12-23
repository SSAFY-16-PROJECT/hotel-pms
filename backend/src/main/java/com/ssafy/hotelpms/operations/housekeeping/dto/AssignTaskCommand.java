package com.ssafy.hotelpms.operations.housekeeping.dto;

public record AssignTaskCommand(
        long taskId,
        long assigneeId,
        long actorId,
        long aiProposalId,
        String reason) {
}
