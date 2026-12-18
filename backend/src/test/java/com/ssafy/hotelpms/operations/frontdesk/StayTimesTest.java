package com.ssafy.hotelpms.operations.frontdesk;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class StayTimesTest {

    private static final LocalDate DEC_10 = LocalDate.parse("2026-12-10");
    private static final LocalTime CHECK_IN = LocalTime.of(15, 0);
    private static final LocalTime CHECK_OUT = LocalTime.of(11, 0);

    @Test
    @DisplayName("도착 일시: ETA 06:00 전이면 다음 날 새벽, 06:00부터는 그날, 없으면 null")
    void arrivalAt_earlyMorning_nextDay() {
        assertThat(StayTimes.arrivalAt(DEC_10, LocalTime.of(2, 0))).isEqualTo(at("2026-12-11T02:00:00"));
        assertThat(StayTimes.arrivalAt(DEC_10, LocalTime.of(6, 0))).isEqualTo(at("2026-12-10T06:00:00"));
        assertThat(StayTimes.arrivalAt(DEC_10, LocalTime.of(16, 0))).isEqualTo(at("2026-12-10T16:00:00"));
        assertThat(StayTimes.arrivalAt(DEC_10, null)).isNull();
    }

    @Test
    @DisplayName("얼리 체크인: 날짜·시각으로 비교, 12/10 예약 손님이 12/11 03:00에 오면 얼리 아님")
    void isEarlyCheckIn_comparesDateTime() {
        assertThat(StayTimes.isEarlyCheckIn(DEC_10, CHECK_IN, at("2026-12-10T13:00:00"))).isTrue();
        assertThat(StayTimes.isEarlyCheckIn(DEC_10, CHECK_IN, at("2026-12-10T15:00:00"))).isFalse();
        assertThat(StayTimes.isEarlyCheckIn(DEC_10, CHECK_IN, at("2026-12-11T03:00:00"))).isFalse();
    }

    @Test
    @DisplayName("퇴실 지연: 체크아웃일 + 체크아웃 시각을 지난 분, 전이면 0")
    void lateMinutes_afterCheckOutTime() {
        assertThat(StayTimes.lateMinutes(DEC_10, CHECK_OUT, at("2026-12-10T12:40:00"))).isEqualTo(100);
        assertThat(StayTimes.lateMinutes(DEC_10, CHECK_OUT, at("2026-12-10T11:00:00"))).isZero();
        assertThat(StayTimes.lateMinutes(DEC_10, CHECK_OUT, at("2026-12-09T23:00:00"))).isZero();
    }

    private static OffsetDateTime at(String localDateTime) {
        return OffsetDateTime.parse(localDateTime + "+09:00");
    }
}
