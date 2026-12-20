package com.ssafy.hotelpms.operations.housekeeping.domain;

import java.time.OffsetDateTime;
import java.util.Comparator;

// FR-B6-05 계산 우선순위. 저장하지 않고 볼 때마다 계산
public record HousekeepingPriority(int rank, String kind, OffsetDateTime arrivalAt, boolean earlyCheckInRequested) {

    public static final Comparator<HousekeepingPriority> ORDER = Comparator
            .comparingInt(HousekeepingPriority::rank)
            .thenComparing(HousekeepingPriority::arrivalAt, Comparator.nullsLast(Comparator.naturalOrder()));

    // checkInAt: 영업일 + 호텔 체크인 시각. 그보다 이른 도착이 얼리 체크인 요청(BR-16)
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
