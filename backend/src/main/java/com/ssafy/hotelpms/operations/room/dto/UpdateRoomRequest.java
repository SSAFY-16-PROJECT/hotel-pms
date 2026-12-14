package com.ssafy.hotelpms.operations.room.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

public record UpdateRoomRequest(
        @NotBlank(message = "호실 번호를 입력하십시오") @Size(max = 10, message = "호실 번호는 10자 이내로 입력하십시오") String roomNo,
        @NotNull(message = "층을 입력하십시오") @Min(value = 1, message = "층은 1 이상이어야 합니다")
        @Max(value = Short.MAX_VALUE, message = "층이 너무 큽니다") Integer floor,
        @NotNull(message = "객실 타입을 고르십시오") Long roomTypeId,
        List<String> features,
        String memo,
        @NotNull(message = "사용 여부를 고르십시오") Boolean active,
        @NotNull Integer version) {
}
