package com.ssafy.mockota.booking;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;

public record BookingCreateRequest(
        @NotBlank @Size(max = 40) String productCode,
        @NotNull LocalDate checkIn,
        @NotNull LocalDate checkOut,
        @NotNull @Min(1) @Max(4) Integer adults,
        @Min(0) @Max(3) Integer children,
        @NotBlank(message = "이름을 입력해 주세요") @Size(max = 100) String guestName,
        @NotBlank(message = "휴대폰 번호를 입력해 주세요.") String phone,
        @Size(max = 100) String email,
        Boolean emailHidden,
        @Pattern(regexp = "[A-Z]{2}") String nationality,
        LocalTime eta,
        @Size(max = 200) String specialRequest) {

    public int childCount() {
        return children == null ? 0 : children;
    }

    public boolean hideEmail() {
        return Boolean.TRUE.equals(emailHidden);
    }
}
