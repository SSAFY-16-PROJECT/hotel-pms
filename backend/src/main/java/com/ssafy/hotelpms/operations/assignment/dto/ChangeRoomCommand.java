package com.ssafy.hotelpms.operations.assignment.dto;

public record ChangeRoomCommand(
        long reservationId,
        long roomId,
        Integer expectedVersion,
        long actorId,
        Long aiProposalId,
        String reason) {
}
