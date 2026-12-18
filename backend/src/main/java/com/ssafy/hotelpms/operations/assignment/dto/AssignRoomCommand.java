package com.ssafy.hotelpms.operations.assignment.dto;

// 화면(OP-07)과 AI 제안 승인(계약 ⑨) 공용. reason은 감사 로그 사유
public record AssignRoomCommand(
        long reservationId,
        long roomId,
        Integer expectedVersion,
        long actorId,
        Long aiProposalId,
        String reason) {
}
