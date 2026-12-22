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
        @NotBlank(message = "상품을 골라 주세요.") @Size(max = 40, message = "상품을 다시 골라 주세요.") String productCode,
        @NotNull(message = "체크인 날짜를 골라 주세요.") LocalDate checkIn,
        @NotNull(message = "체크아웃 날짜를 골라 주세요.") LocalDate checkOut,
        @NotNull(message = ADULTS) @Min(value = 1, message = ADULTS) @Max(value = 4, message = ADULTS) Integer adults,
        @Min(value = 0, message = CHILDREN) @Max(value = 3, message = CHILDREN) Integer children,
        @NotBlank(message = "이름을 입력해 주세요.")
        @Size(max = 100, message = "이름은 100자까지 입력할 수 있어요.") String guestName,
        @NotBlank(message = "휴대폰 번호를 입력해 주세요.") String phone,
        @Size(max = 100, message = "이메일은 100자까지 입력할 수 있어요.") String email,
        Boolean emailHidden,
        @Pattern(regexp = "[A-Z]{2}", message = "국적은 KR처럼 영문 두 글자로 입력해 주세요.") String nationality,
        LocalTime eta,
        @Size(max = 200, message = "요청 사항은 200자까지 입력할 수 있어요.") String specialRequest) {

    private static final String ADULTS = "성인은 1명에서 4명까지 입력할 수 있어요.";
    private static final String CHILDREN = "아동은 0명에서 3명까지 입력할 수 있어요.";

    public int childCount() {
        return children == null ? 0 : children;
    }

    public boolean hideEmail() {
        return Boolean.TRUE.equals(emailHidden);
    }
}
