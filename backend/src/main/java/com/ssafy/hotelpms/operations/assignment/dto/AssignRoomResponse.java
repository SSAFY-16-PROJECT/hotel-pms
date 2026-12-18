package com.ssafy.hotelpms.operations.assignment.dto;

import com.ssafy.hotelpms.operations.assignment.domain.TypeChange;
import java.time.LocalDate;

// OP-07 응답
public record AssignRoomResponse(
        long reservationId,
        int version,
        String roomTypeCode,
        String bookedRoomTypeCode,
        boolean upgraded,
        TypeChange typeChange,
        AssignmentItem assignment,
        Long releasedAssignmentId) {

    public record AssignmentItem(
            long assignmentId,
            long roomId,
            String roomNo,
            LocalDate startDate,
            LocalDate endDate) {
    }
}
