package com.ssafy.hotelpms.operations.housekeeping.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record IssueReportRequest(
        @NotBlank(message = "내용을 입력하십시오")
        @Size(max = 200, message = "200자 이내로 입력하십시오") String memo) {
}
