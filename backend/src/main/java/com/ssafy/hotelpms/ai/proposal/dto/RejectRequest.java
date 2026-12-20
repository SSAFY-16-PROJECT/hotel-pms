package com.ssafy.hotelpms.ai.proposal.dto;

import com.ssafy.hotelpms.ai.proposal.domain.RejectReason;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

// AP-08. 기타면 메모 필수(서비스에서 검사)
public record RejectRequest(
        @NotEmpty(message = "거절할 제안을 고르십시오")
        @Size(max = 100, message = "한 번에 100건까지 거절할 수 있습니다") List<Long> ids,
        @NotNull(message = "사유를 고르십시오") RejectReason reason,
        @Size(max = 500, message = "500자 이내로 입력하십시오") String memo) {
}
