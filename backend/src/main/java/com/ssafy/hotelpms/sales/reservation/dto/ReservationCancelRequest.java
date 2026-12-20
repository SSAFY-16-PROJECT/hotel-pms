package com.ssafy.hotelpms.sales.reservation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ReservationCancelRequest(
        @NotBlank(message = "취소 사유를 입력하십시오")
        @Size(max = 500, message = "취소 사유는 500자 이내로 입력하십시오") String reason,
        @NotNull Boolean hotelFault,
        @NotNull Long expectedRefundAmount,
        @NotNull Integer version,
        Long overbookingCaseId,
        @Pattern(regexp = "CANCEL|WALK", message = "처리 방법을 고르십시오") String overbookingMethod) {
}
