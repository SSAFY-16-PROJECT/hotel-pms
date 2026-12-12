package com.ssafy.hotelpms.common.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "아이디를 입력하십시오") String loginId,
        @NotBlank(message = "비밀번호를 입력하십시오") String password) {
}
