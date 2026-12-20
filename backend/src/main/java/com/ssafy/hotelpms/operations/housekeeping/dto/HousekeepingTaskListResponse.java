package com.ssafy.hotelpms.operations.housekeeping.dto;

import java.time.LocalDate;
import java.util.List;

public record HousekeepingTaskListResponse(
        LocalDate businessDate,
        LocalDate date,
        boolean editable,
        Counts counts,
        List<HousekeepingTaskRow> tasks,
        List<StaffSummary> staff) {

    public record Counts(int all, int unassigned, int assigned, int inProgress, int done) {
    }

    public record StaffSummary(
            long userId,
            String loginId,
            String name,
            int taskCount,
            int remainingCount,
            List<Integer> floors) {
    }
}
