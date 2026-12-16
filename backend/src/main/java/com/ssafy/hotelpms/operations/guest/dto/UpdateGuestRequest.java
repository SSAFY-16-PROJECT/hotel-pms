package com.ssafy.hotelpms.operations.guest.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// phone·email: null 유지, email 빈 문자열은 삭제(OP-23)
public record UpdateGuestRequest(
        @Size(max = 50, message = "한글 이름은 50자 이내로 입력하십시오") String nameKo,
        @Size(max = 100, message = "영문 이름은 100자 이내로 입력하십시오") String nameEn,
        @Pattern(regexp = "\\s*|[A-Za-z]{2}", message = "국적은 영문 두 글자로 입력하십시오") String nationality,
        String phone,
        @Size(max = 100, message = "이메일은 100자 이내로 입력하십시오")
        @Email(message = "이메일 형식이 올바르지 않습니다") String email,
        String preferenceMemo,
        @NotNull Integer version) {
}
