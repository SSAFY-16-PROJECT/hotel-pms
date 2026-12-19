package com.ssafy.hotelpms.ai.proposal.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

// AP-07. 고친 값은 받지 않음(고쳐서 승인은 AP-06)
public record BulkApproveRequest(
        @NotEmpty(message = "승인할 제안을 고르십시오")
        @Size(max = 100, message = "한 번에 100건까지 승인할 수 있습니다") List<Long> ids) {
}
