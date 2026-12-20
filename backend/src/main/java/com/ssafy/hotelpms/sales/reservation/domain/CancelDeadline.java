package com.ssafy.hotelpms.sales.reservation.domain;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

public final class CancelDeadline {

    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalTime LAST_MINUTE = LocalTime.of(23, 59);

    private CancelDeadline() {
    }

    public static OffsetDateTime of(LocalDate checkInDate, Short freeCancelDays) {
        if (freeCancelDays == null) {
            return null;
        }
        return checkInDate.minusDays(freeCancelDays).atTime(LAST_MINUTE).atZone(SEOUL).toOffsetDateTime();
    }

    public static boolean isPassed(LocalDate checkInDate, Short freeCancelDays, OffsetDateTime now) {
        if (freeCancelDays == null) {
            return true;
        }
        LocalDate lastFreeDay = checkInDate.minusDays(freeCancelDays);
        return !now.isBefore(lastFreeDay.plusDays(1).atStartOfDay(SEOUL).toOffsetDateTime());
    }
}
