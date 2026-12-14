package com.ssafy.hotelpms.common.setting.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;

public record UpdateHotelSettingRequest(
        @NotBlank(message = "호텔 이름을 입력하십시오") @Size(max = 100, message = "호텔 이름은 100자 이내로 입력하십시오") String name,
        @NotNull(message = "체크인 시각을 입력하십시오") LocalTime checkInTime,
        @NotNull(message = "체크아웃 시각을 입력하십시오") LocalTime checkOutTime,
        @NotNull(message = "일 마감 시각을 입력하십시오") LocalTime nightAuditTime,
        @NotNull Integer version) {

    @AssertTrue(message = "체크아웃 시각은 체크인 시각보다 빨라야 합니다")
    public boolean isCheckOutBeforeCheckIn() {
        return checkInTime == null || checkOutTime == null || checkOutTime.isBefore(checkInTime);
    }
}
