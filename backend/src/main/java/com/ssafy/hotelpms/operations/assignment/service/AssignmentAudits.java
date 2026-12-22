package com.ssafy.hotelpms.operations.assignment.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.room.domain.Room;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

// 배정 감사 로그 모양 한 곳: reservationId로 예약 변경 이력 검색(SA-21)
final class AssignmentAudits {

    private static final String AUDIT_TARGET = "ROOM_ASSIGNMENT";

    private AssignmentAudits() {
    }

    static AuditEntry released(AuditActor actor, RoomAssignment assignment, String reason) {
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("reservationId", assignment.getReservationId());
        before.put("roomId", assignment.getRoomId());
        before.put("startDate", assignment.getStartDate());
        before.put("endDate", assignment.getEndDate());
        before.put("releasedAt", null);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("reservationId", assignment.getReservationId());
        after.put("releasedAt", assignment.getReleasedAt());
        return new AuditEntry(actor, AuditAction.RELEASE, AUDIT_TARGET, assignment.getId(), before, after, reason);
    }

    static AuditEntry shortened(AuditActor actor, RoomAssignment assignment, Room room, LocalDate oldEndDate,
            String reason) {
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("reservationId", assignment.getReservationId());
        before.put("endDate", oldEndDate);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("reservationId", assignment.getReservationId());
        after.put("roomNo", room.getRoomNo());
        after.put("startDate", assignment.getStartDate());
        after.put("endDate", assignment.getEndDate());
        return new AuditEntry(actor, AuditAction.UPDATE, AUDIT_TARGET, assignment.getId(), before, after, reason);
    }

    static AuditEntry created(AuditActor actor, RoomAssignment assignment, Room room, String reason) {
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("reservationId", assignment.getReservationId());
        after.put("roomId", room.getId());
        after.put("roomNo", room.getRoomNo());
        after.put("startDate", assignment.getStartDate());
        after.put("endDate", assignment.getEndDate());
        after.put("aiProposalId", assignment.getAiProposalId());
        return new AuditEntry(actor, AuditAction.CREATE, AUDIT_TARGET, assignment.getId(), null, after, reason);
    }
}
