package com.ssafy.hotelpms.sales.rate.dto;

import com.ssafy.hotelpms.sales.rate.domain.CancelPolicy;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record CreateRatePlanRequest(
        @NotBlank(message = "코드를 입력하십시오")
        @Pattern(regexp = "[A-Z0-9]{0,20}", message = "코드는 영문 대문자와 숫자 20자 이내로 입력하십시오") String code,
        @NotBlank(message = "한글 이름을 입력하십시오") @Size(max = 50, message = "한글 이름은 50자 이내로 입력하십시오") String nameKo,
        @NotBlank(message = "영문 이름을 입력하십시오") @Size(max = 50, message = "영문 이름은 50자 이내로 입력하십시오") String nameEn,
        @NotNull(message = "취소 정책을 고르십시오") CancelPolicy cancelPolicy,
        @Min(value = 0, message = "무료 취소 기한은 0 이상이어야 합니다")
        @Max(value = Short.MAX_VALUE, message = "무료 취소 기한이 너무 깁니다") Integer freeCancelDays,
        @NotNull(message = "판매 여부를 고르십시오") Boolean onSale,
        @NotNull(message = "객실 타입마다 기본 요금을 입력하십시오") List<BaseRate> baseRates) {

    public record BaseRate(Long roomTypeId, Long amount) {
    }
}
