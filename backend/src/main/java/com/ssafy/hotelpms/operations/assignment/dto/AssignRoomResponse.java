package com.ssafy.hotelpms.operations.assignment.dto;

import com.ssafy.hotelpms.operations.assignment.domain.TypeChange;
import java.time.LocalDate;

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
