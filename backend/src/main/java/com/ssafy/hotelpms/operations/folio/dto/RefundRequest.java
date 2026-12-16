package com.ssafy.hotelpms.operations.folio.dto;

import com.ssafy.hotelpms.operations.folio.domain.PaymentMethod;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

// OP-18 요청: reason은 description으로 저장
public record RefundRequest(
        @NotNull(message = "환불할 결제를 선택하십시오") Long refItemId,
        @NotNull(message = "환불 수단을 선택하십시오") PaymentMethod method,
        @NotNull(message = "금액을 입력하십시오")
        @Positive(message = "0원보다 큰 금액을 입력하십시오") Long amount,
        @NotBlank(message = "사유를 입력하십시오")
        @Size(max = 200, message = "사유는 200자 이내로 입력하십시오") String reason) {
}
