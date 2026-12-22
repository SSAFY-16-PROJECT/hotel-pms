package com.ssafy.hotelpms.ai.proposal.hkassign.dto;

import java.time.LocalDate;
import java.util.UUID;

public record HkAssignRunResponse(
        UUID batchId,
        LocalDate targetBusinessDate,
        int createdCount,
        int assigneeCount,
        int expiredCount,
        boolean memoSummarized) {
}
