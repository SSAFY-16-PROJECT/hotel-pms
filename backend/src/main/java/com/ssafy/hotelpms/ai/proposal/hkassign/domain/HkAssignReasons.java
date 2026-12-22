package com.ssafy.hotelpms.ai.proposal.hkassign.domain;

import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskType;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

public final class HkAssignReasons {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final int EARLY_MORNING_END_HOUR = 6;

    private HkAssignReasons() {
    }

    public static String of(HkAssignment assignment) {
        return cause(assignment.job()) + ", " + grouping(assignment);
    }

    private static String cause(CleaningJob job) {
        if (!job.isArrival()) {
            return job.taskType() == HousekeepingTaskType.CHECKOUT ? "퇴실 정비" : "연박 정비";
        }
        boolean isEarlyMorning = arrivalAt(job).getHour() < EARLY_MORNING_END_HOUR;
        return (isEarlyMorning ? "새벽 " : "") + arrivalTime(job) + " 도착 예정"
                + (job.priority().earlyCheckInRequested() ? "(얼리 체크인)" : "");
    }

    public static String arrivalTime(CleaningJob job) {
        return TIME.format(arrivalAt(job));
    }

    private static ZonedDateTime arrivalAt(CleaningJob job) {
        return job.priority().arrivalAt().atZoneSameInstant(StayTimes.SEOUL);
    }

    private static String grouping(HkAssignment assignment) {
        return assignment.sameFloorCount() > 1
                ? "%d층 %d실 묶음".formatted(assignment.job().floor(), assignment.sameFloorCount())
                : "작업 수 맞춤";
    }
}
