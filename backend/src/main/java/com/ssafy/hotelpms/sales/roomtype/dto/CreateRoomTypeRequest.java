package com.ssafy.hotelpms.sales.roomtype.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public record CreateRoomTypeRequest(
        @NotBlank(message = "코드를 입력하십시오")
        @Pattern(regexp = "[A-Z0-9]{0,10}", message = "코드는 영문 대문자와 숫자 10자 이내로 입력하십시오") String code,
        @NotBlank(message = "한글 이름을 입력하십시오") @Size(max = 50, message = "한글 이름은 50자 이내로 입력하십시오") String nameKo,
        @NotBlank(message = "영문 이름을 입력하십시오") @Size(max = 50, message = "영문 이름은 50자 이내로 입력하십시오") String nameEn,
        @NotNull(message = "순위를 입력하십시오") @Min(value = 1, message = "순위는 1 이상이어야 합니다")
        @Max(value = Short.MAX_VALUE, message = "순위가 너무 큽니다") Integer rank,
        @NotNull(message = "기준 인원을 입력하십시오") @Min(value = 1, message = "기준 인원은 1 이상이어야 합니다")
        @Max(value = Short.MAX_VALUE, message = "기준 인원이 너무 큽니다") Integer baseOccupancy,
        @NotNull(message = "최대 인원을 입력하십시오") @Min(value = 1, message = "최대 인원은 1 이상이어야 합니다")
        @Max(value = Short.MAX_VALUE, message = "최대 인원이 너무 큽니다") Integer maxOccupancy,
        String description,
        @NotNull(message = "오버부킹 허용률을 입력하십시오")
        @DecimalMin(value = "0", message = "오버부킹 허용률은 0 이상 1 미만이어야 합니다")
        @DecimalMax(value = "1", inclusive = false, message = "오버부킹 허용률은 0 이상 1 미만이어야 합니다")
        @Digits(integer = 1, fraction = 3, message = "오버부킹 허용률은 소수 셋째 자리까지 입력하십시오") BigDecimal overbookRate,
        @NotNull(message = "판매 여부를 고르십시오") Boolean onSale,
        @NotNull(message = "요금제마다 기본 요금을 입력하십시오") List<BaseRate> baseRates) {

    public record BaseRate(Long ratePlanId, Long amount) {
    }
}
