package com.ssafy.hotelpms.operations.frontdesk.domain;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

public final class StayTimes {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private static final LocalTime EARLY_MORNING_END = LocalTime.of(6, 0);

    private StayTimes() {
    }

    public static OffsetDateTime now() {
        return OffsetDateTime.now(SEOUL);
    }

    public static OffsetDateTime arrivalAt(LocalDate checkInDate, LocalTime eta) {
        if (eta == null) {
            return null;
        }
        LocalDate arrivalDate = eta.isBefore(EARLY_MORNING_END) ? checkInDate.plusDays(1) : checkInDate;
        return at(arrivalDate, eta);
    }

    public static boolean isEarlyCheckIn(LocalDate checkInDate, LocalTime checkInTime, OffsetDateTime checkedInAt) {
        return checkedInAt.isBefore(at(checkInDate, checkInTime));
    }

    public static int lateMinutes(LocalDate checkOutDate, LocalTime checkOutTime, OffsetDateTime now) {
        OffsetDateTime due = at(checkOutDate, checkOutTime);
        return now.isAfter(due) ? (int) Duration.between(due, now).toMinutes() : 0;
    }

    public static OffsetDateTime at(LocalDate date, LocalTime time) {
        return date.atTime(time).atZone(SEOUL).toOffsetDateTime();
    }
}
