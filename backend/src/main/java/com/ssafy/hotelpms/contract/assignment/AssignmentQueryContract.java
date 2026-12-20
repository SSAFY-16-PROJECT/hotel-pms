package com.ssafy.hotelpms.contract.assignment;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

public interface AssignmentQueryContract {

    Map<Long, CurrentAssignment> findCurrentAssignments(Collection<Long> reservationIds);

    Optional<AssignmentPreview> previewDatesChange(long reservationId, long roomTypeId, LocalDate checkInDate,
            LocalDate checkOutDate);

    record CurrentAssignment(
            long reservationId,
            long roomId,
            String roomNo,
            String hkStatus,
            LocalDate startDate,
            LocalDate endDate) {
    }

    enum Effect {
        KEEP,
        MOVE_DATES,
        RELEASE
    }

    enum ReleaseReason {
        CONFLICT,
        TYPE_CHANGED
    }

    record AssignmentPreview(String roomNo, Effect effect, ReleaseReason releaseReason, LocalDate conflictDate) {
    }
}
