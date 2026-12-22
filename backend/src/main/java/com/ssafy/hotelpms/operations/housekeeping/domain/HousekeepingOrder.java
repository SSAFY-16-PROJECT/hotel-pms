package com.ssafy.hotelpms.operations.housekeeping.domain;

import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

public final class HousekeepingOrder {

    private HousekeepingOrder() {
    }

    public static Comparator<HousekeepingTask> waiting(Function<HousekeepingTask, HousekeepingPriority> priorityOf) {
        return Comparator.comparing(HousekeepingTask::getSeq, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(priorityOf, HousekeepingPriority.ORDER)
                .thenComparing(HousekeepingTask::getId);
    }

    public static int insertIndex(List<HousekeepingPriority> waiting, HousekeepingPriority added) {
        for (int i = 0; i < waiting.size(); i++) {
            if (HousekeepingPriority.ORDER.compare(waiting.get(i), added) > 0) {
                return i;
            }
        }
        return waiting.size();
    }
}
