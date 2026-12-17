package com.ssafy.hotelpms.sales.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.inventory.domain.Weekday;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TargetDatesTest {

    private static final LocalDate BUSINESS_DATE = LocalDate.of(2026, 12, 4);
    private static final Set<Weekday> ALL = EnumSet.allOf(Weekday.class);

    @Test
    @DisplayName("고른 요일만 남기고, 영업일 전 날짜는 따로 모은다")
    void select_filtersWeekdaysAndSkipsPast() {
        TargetDates target = TargetDates.select(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 13),
                EnumSet.of(Weekday.TUE, Weekday.SAT), BUSINESS_DATE);

        assertThat(target.dates()).containsExactly(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 8),
                LocalDate.of(2026, 12, 12));
        assertThat(target.skippedPastDates()).containsExactly(LocalDate.of(2026, 12, 1));
    }

    @Test
    @DisplayName("영업일 당일은 고칠 수 있다")
    void select_businessDateIncluded() {
        TargetDates target = TargetDates.select(BUSINESS_DATE, BUSINESS_DATE, ALL, BUSINESS_DATE);

        assertThat(target.dates()).containsExactly(BUSINESS_DATE);
        assertThat(target.skippedPastDates()).isEmpty();
    }

    @Test
    @DisplayName("고른 날이 모두 지난 날짜면 S012")
    void select_allPast_throws() {
        assertThatThrownBy(() -> TargetDates.select(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3), ALL,
                BUSINESS_DATE))
                .isInstanceOfSatisfying(CustomException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(SalesErrorCode.PAST_DATE));
    }

    @Test
    @DisplayName("끝이 시작보다 빠르면 C002")
    void select_toBeforeFrom_throws() {
        assertThatThrownBy(() -> TargetDates.select(LocalDate.of(2026, 12, 6), LocalDate.of(2026, 12, 5), ALL,
                BUSINESS_DATE))
                .isInstanceOfSatisfying(CustomException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT));
    }

    @Test
    @DisplayName("고른 요일이 기간에 없으면 빈 결과")
    void select_noMatchingWeekday_empty() {
        TargetDates target = TargetDates.select(BUSINESS_DATE, BUSINESS_DATE, EnumSet.of(Weekday.MON),
                BUSINESS_DATE);

        assertThat(target.dates()).isEmpty();
        assertThat(target.skippedPastDates()).isEmpty();
    }
}
