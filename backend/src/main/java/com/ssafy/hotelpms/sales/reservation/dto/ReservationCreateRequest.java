package com.ssafy.hotelpms.sales.reservation.dto;

import com.ssafy.hotelpms.sales.reservation.domain.BookingRoute;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;

public record ReservationCreateRequest(
        @NotNull Long roomTypeId,
        @NotNull Long ratePlanId,
        @NotNull LocalDate checkInDate,
        @NotNull LocalDate checkOutDate,
        @NotNull Integer adults,
        @NotNull Integer children,
        @NotNull @Valid GuestInput guest,
        LocalTime eta,
        BookingRoute bookingRoute,
        String specialRequest,
        @NotNull @Pattern(regexp = "CARD|BANK_TRANSFER|CASH", message = "결제 수단을 고르십시오") String paymentMethod,
        @NotNull Boolean paymentConfirmed,
        @NotNull Long expectedTotalAmount) {

    public record GuestInput(
            Long guestId,
            @Size(max = 50, message = "한글 이름은 50자 이내로 입력하십시오") String nameKo,
            @Size(max = 100, message = "영문 이름은 100자 이내로 입력하십시오") String nameEn,
            String nationality,
            String phone,
            @Email(message = "이메일 형식이 올바르지 않습니다")
            @Size(max = 100, message = "이메일은 100자 이내로 입력하십시오") String email) {
    }
}
