package com.ssafy.hotelpms.operations.room.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record CreateOutOfOrderRequest(
        @NotNull(message = "시작일을 입력하십시오") LocalDate startDate,
        @NotNull(message = "마지막 날을 입력하십시오") LocalDate endDate,
        @NotBlank(message = "사유를 입력하십시오") @Size(max = 200, message = "사유는 200자 이내로 입력하십시오") String reason) {
}
