package com.ssafy.hotelpms.ai.proposal.hkassign.domain;

import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingPriority;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskType;
import java.util.List;

public record StaffQueue(
        long userId,
        String name,
        List<HousekeepingTaskType> finished,
        CurrentTask cleaning,
        List<CurrentTask> waiting,
        int lastStartedSeq) {

    public record CurrentTask(HousekeepingTaskType taskType, int floor, HousekeepingPriority priority, Integer seq) {
    }
}
