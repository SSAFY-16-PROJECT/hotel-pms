package com.ssafy.hotelpms.sales.inventory.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.inventory.domain.Weekday;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public record TargetDates(List<LocalDate> dates, List<LocalDate> skippedPastDates) {

    public static TargetDates select(LocalDate from, LocalDate to, Collection<Weekday> weekdays,
            LocalDate businessDate) {
        if (to.isBefore(from)) {
            CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
            throw new CustomException(errorCode, errorCode.getMessage(),
                    List.of(new FieldErrorResponse("to", "끝 날짜는 시작 날짜보다 빠를 수 없습니다")));
        }
        Set<DayOfWeek> days = weekdays.stream().map(Weekday::dayOfWeek).collect(Collectors.toSet());
        List<LocalDate> dates = new ArrayList<>();
        List<LocalDate> skipped = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            if (!days.contains(date.getDayOfWeek())) {
                continue;
            }
            (date.isBefore(businessDate) ? skipped : dates).add(date);
        }
        if (dates.isEmpty() && !skipped.isEmpty()) {
            throw new CustomException(SalesErrorCode.PAST_DATE);
        }
        return new TargetDates(List.copyOf(dates), List.copyOf(skipped));
    }

    public static CustomException outOfInventoryRange(Collection<LocalDate> dates) {
        SalesErrorCode errorCode = SalesErrorCode.OUT_OF_INVENTORY_RANGE;
        return new CustomException(errorCode, errorCode.getMessage(),
                Map.of("dates", dates.stream().distinct().sorted().toList()));
    }
}
