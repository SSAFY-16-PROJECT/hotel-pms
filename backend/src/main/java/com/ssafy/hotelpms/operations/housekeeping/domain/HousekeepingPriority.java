package com.ssafy.hotelpms.operations.housekeeping.domain;

import java.time.OffsetDateTime;
import java.util.Comparator;

public record HousekeepingPriority(int rank, String kind, OffsetDateTime arrivalAt, boolean earlyCheckInRequested) {

    public static final Comparator<HousekeepingPriority> ORDER = Comparator
            .comparingInt(HousekeepingPriority::rank)
            .thenComparing(HousekeepingPriority::arrivalAt, Comparator.nullsLast(Comparator.naturalOrder()));

    public static HousekeepingPriority of(HousekeepingTaskType taskType, OffsetDateTime arrivalAt,
            OffsetDateTime checkInAt) {
        if (arrivalAt != null) {
            return new HousekeepingPriority(1, "ARRIVAL", arrivalAt, arrivalAt.isBefore(checkInAt));
        }
        return taskType == HousekeepingTaskType.CHECKOUT
                ? new HousekeepingPriority(2, "CHECKOUT", null, false)
                : new HousekeepingPriority(3, "STAYOVER", null, false);
    }
}
