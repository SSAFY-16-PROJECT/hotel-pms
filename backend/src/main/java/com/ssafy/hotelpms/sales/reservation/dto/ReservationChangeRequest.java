package com.ssafy.hotelpms.sales.reservation.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;

public record ReservationChangeRequest(
        @NotNull LocalDate checkInDate,
        @NotNull LocalDate checkOutDate,
        @NotNull Integer adults,
        @NotNull Integer children,
        @NotNull Long roomTypeId,
        @Pattern(regexp = "CARD|BANK_TRANSFER|CASH", message = "결제 수단을 고르십시오") String paymentMethod,
        @NotNull Long expectedNewTotalAmount,
        @NotNull Integer version) {
}
