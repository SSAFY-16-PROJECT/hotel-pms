package com.ssafy.hotelpms.ai.proposal.hkassign.domain;

import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingPriority;

public record HkAssignPayload(
        long requestedBy,
        long taskId,
        long roomId,
        String roomNo,
        int floor,
        String taskType,
        String priority,
        long assigneeId,
        int seq,
        String memoSummary) {

    public static HkAssignPayload of(HkAssignment assignment, String memoSummary, long requestedBy) {
        CleaningJob job = assignment.job();
        return new HkAssignPayload(requestedBy, job.taskId(), job.roomId(), job.roomNo(), job.floor(),
                job.taskType().name(), priorityOf(job), assignment.assigneeId(), assignment.seq(), memoSummary);
    }

    private static String priorityOf(CleaningJob job) {
        HousekeepingPriority priority = job.priority();
        if (!job.isArrival()) {
            return job.taskType().name();
        }
        return priority.earlyCheckInRequested() ? "EARLY_CHECK_IN" : "ARRIVAL_SOON";
    }
}
