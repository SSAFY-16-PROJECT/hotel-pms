package com.ssafy.hotelpms.operations.assignment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ChangeRoomRequest(
        @NotNull(message = "옮길 호실을 고르십시오") Long roomId,
        @NotBlank(message = "사유를 고르십시오")
        @Pattern(regexp = "OUT_OF_ORDER|GUEST_REQUEST|OTHER", message = "사유를 고르십시오") String reasonCode,
        @Size(max = 200, message = "사유는 200자 이내로 입력하십시오") String reasonText,
        @NotNull Integer version) {
}
