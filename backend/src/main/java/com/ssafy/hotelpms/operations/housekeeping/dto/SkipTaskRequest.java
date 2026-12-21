package com.ssafy.hotelpms.operations.housekeeping.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

// SUPERSEDED는 시스템만 씀
public record SkipTaskRequest(
        @NotBlank(message = "건너뛸 이유를 고르십시오")
        @Pattern(regexp = "DND|REFUSED", message = "건너뛸 이유를 고르십시오") String reason) {
}
