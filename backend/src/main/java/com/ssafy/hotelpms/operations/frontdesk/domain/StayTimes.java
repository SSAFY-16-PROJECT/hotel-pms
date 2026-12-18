package com.ssafy.hotelpms.operations.frontdesk.domain;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

// 투숙 날짜·시각 계산 단일 지점(BR-16, D-29)
public final class StayTimes {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private static final LocalTime EARLY_MORNING_END = LocalTime.of(6, 0);

    private StayTimes() {
    }

    // ETA가 06:00 전이면 다음 날 새벽
    public static OffsetDateTime arrivalAt(LocalDate checkInDate, LocalTime eta) {
        if (eta == null) {
            return null;
        }
        LocalDate arrivalDate = eta.isBefore(EARLY_MORNING_END) ? checkInDate.plusDays(1) : checkInDate;
        return arrivalDate.atTime(eta).atZone(SEOUL).toOffsetDateTime();
    }
}
