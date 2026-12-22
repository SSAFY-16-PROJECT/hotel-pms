package com.ssafy.hotelpms.ai.proposal.hkassign.domain;

import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingPriority;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskType;
import java.util.Comparator;

public record CleaningJob(
        long taskId,
        int taskVersion,
        long roomId,
        String roomNo,
        int floor,
        HousekeepingTaskType taskType,
        HousekeepingPriority priority,
        String memo) {

    public static final Comparator<CleaningJob> BY_FLOOR = Comparator.comparingInt(CleaningJob::floor)
            .thenComparing(CleaningJob::roomNo)
            .thenComparing(CleaningJob::taskId);

    public static final Comparator<CleaningJob> BY_URGENCY = Comparator
            .comparing(CleaningJob::priority, HousekeepingPriority.ORDER)
            .thenComparing(BY_FLOOR);

    public boolean isArrival() {
        return priority.arrivalAt() != null;
    }

    public boolean hasMemo() {
        return memo != null && !memo.isBlank();
    }
}
