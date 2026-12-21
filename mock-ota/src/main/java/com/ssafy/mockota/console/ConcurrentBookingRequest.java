package com.ssafy.mockota.console;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

public record ConcurrentBookingRequest(
        @NotBlank String productCode,
        @NotNull LocalDate stayDate,
        @NotNull @Min(2) @Max(10) Integer count) {
}
