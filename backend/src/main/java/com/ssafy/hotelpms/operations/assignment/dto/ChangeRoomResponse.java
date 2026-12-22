package com.ssafy.hotelpms.operations.assignment.dto;

import com.ssafy.hotelpms.operations.assignment.domain.TypeChange;
import com.ssafy.hotelpms.operations.assignment.dto.AssignRoomResponse.AssignmentItem;
import java.time.LocalDate;
import java.time.OffsetDateTime;

public record ChangeRoomResponse(
        long reservationId,
        int version,
        String roomTypeCode,
        boolean upgraded,
        TypeChange typeChange,
        OldAssignment oldAssignment,
        AssignmentItem newAssignment) {

    public record OldAssignment(
            long assignmentId,
            String roomNo,
            LocalDate endDate,
            OffsetDateTime releasedAt) {
    }
}
