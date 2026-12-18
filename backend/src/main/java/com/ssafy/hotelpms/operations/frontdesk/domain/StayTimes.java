package com.ssafy.hotelpms.operations.frontdesk.domain;

import java.time.Duration;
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

    public static OffsetDateTime now() {
        return OffsetDateTime.now(SEOUL);
    }

    // ETA가 06:00 전이면 다음 날 새벽
    public static OffsetDateTime arrivalAt(LocalDate checkInDate, LocalTime eta) {
        if (eta == null) {
            return null;
        }
        LocalDate arrivalDate = eta.isBefore(EARLY_MORNING_END) ? checkInDate.plusDays(1) : checkInDate;
        return at(arrivalDate, eta);
    }

    // 시각만이 아니라 날짜·시각으로 비교: 자정 넘은 새벽 도착은 얼리 체크인이 아님(FR-B4-04)
    public static boolean isEarlyCheckIn(LocalDate checkInDate, LocalTime checkInTime, OffsetDateTime checkedInAt) {
        return checkedInAt.isBefore(at(checkInDate, checkInTime));
    }

    public static int lateMinutes(LocalDate checkOutDate, LocalTime checkOutTime, OffsetDateTime now) {
        OffsetDateTime due = at(checkOutDate, checkOutTime);
        return now.isAfter(due) ? (int) Duration.between(due, now).toMinutes() : 0;
    }

    private static OffsetDateTime at(LocalDate date, LocalTime time) {
        return date.atTime(time).atZone(SEOUL).toOffsetDateTime();
    }
}
