package com.ssafy.hotelpms.operations.assignment.dto;

public record AssignRoomCommand(
        long reservationId,
        long roomId,
        Integer expectedVersion,
        long actorId,
        Long aiProposalId,
        String reason) {
}
