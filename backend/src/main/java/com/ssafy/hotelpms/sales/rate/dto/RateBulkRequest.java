package com.ssafy.hotelpms.sales.rate.dto;

import com.ssafy.hotelpms.sales.inventory.domain.Weekday;
import com.ssafy.hotelpms.sales.rate.domain.RateBulkMethod;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

public record RateBulkRequest(
        @NotNull(message = "객실 타입을 고르십시오") Long roomTypeId,
        @NotNull(message = "시작 날짜를 입력하십시오") LocalDate from,
        @NotNull(message = "끝 날짜를 입력하십시오") LocalDate to,
        @NotEmpty(message = "요일을 하나 이상 고르십시오") Set<Weekday> weekdays,
        List<Long> ratePlanIds,
        @NotNull(message = "변경 방식을 고르십시오") RateBulkMethod method,
        Long amount,
        BigDecimal rate) {
}
