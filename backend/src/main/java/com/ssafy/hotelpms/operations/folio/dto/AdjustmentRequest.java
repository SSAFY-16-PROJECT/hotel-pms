package com.ssafy.hotelpms.operations.folio.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// OP-19 요청: 금액은 받지 않음(원 항목의 반대 부호)
public record AdjustmentRequest(
        @NotNull(message = "조정할 항목을 선택하십시오") Long refItemId,
        @NotBlank(message = "사유를 입력하십시오")
        @Size(max = 200, message = "사유는 200자 이내로 입력하십시오") String reason) {
}
