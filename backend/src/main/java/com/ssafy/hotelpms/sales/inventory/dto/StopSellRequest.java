package com.ssafy.hotelpms.sales.inventory.dto;

import com.ssafy.hotelpms.sales.inventory.domain.Weekday;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.Set;

public record StopSellRequest(
        @NotNull(message = "객실 타입을 고르십시오") Long roomTypeId,
        @NotNull(message = "시작 날짜를 입력하십시오") LocalDate from,
        @NotNull(message = "끝 날짜를 입력하십시오") LocalDate to,
        @NotEmpty(message = "요일을 하나 이상 고르십시오") Set<Weekday> weekdays,
        @NotNull(message = "켜기 또는 끄기를 고르십시오") Boolean stopSell) {
}
