package com.ssafy.mockota.console;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

public record ConcurrentBookingRequest(
        @NotBlank(message = "상품을 골라 주세요.") String productCode,
        @NotNull(message = "숙박일을 골라 주세요.") LocalDate stayDate,
        @NotNull(message = COUNT) @Min(value = 2, message = COUNT) @Max(value = 10, message = COUNT) Integer count) {

    private static final String COUNT = "건수는 2건에서 10건까지 입력할 수 있어요.";
}
