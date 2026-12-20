package com.ssafy.hotelpms.operations.room.dto;

import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// reason: 점검 반려(CLEAN → DIRTY) 때 필수
public record ChangeHkStatusRequest(
        @NotNull(message = "바꿀 상태를 선택하십시오") HkStatus to,
        @Size(max = 500, message = "반려 사유는 500자 이내로 입력하십시오") String reason) {
}
