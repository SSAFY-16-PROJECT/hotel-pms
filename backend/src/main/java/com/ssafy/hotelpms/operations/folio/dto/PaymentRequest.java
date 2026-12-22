package com.ssafy.hotelpms.operations.folio.dto;

import com.ssafy.hotelpms.operations.folio.domain.PaymentMethod;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

// OP-17 요청
public record PaymentRequest(
        @NotNull(message = "결제 수단을 선택하십시오") PaymentMethod method,
        @NotNull(message = "금액을 입력하십시오")
        @Positive(message = "0원보다 큰 금액을 입력하십시오")
        @Max(value = 100_000_000, message = "1억 원 이하로 입력하십시오") Long amount,
        @Size(max = 200, message = "내용은 200자 이내로 입력하십시오") String description) {
}
