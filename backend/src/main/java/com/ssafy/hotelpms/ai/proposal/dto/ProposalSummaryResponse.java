package com.ssafy.hotelpms.ai.proposal.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

// AP-03 승인 대기 건수
public record ProposalSummaryResponse(int proposedCount, List<KindSummary> kinds) {

    public record KindSummary(String kind, int proposedCount, LatestBatch latestBatch) {
    }

    public record LatestBatch(
            UUID batchId,
            LocalDate targetBusinessDate,
            int proposedCount,
            OffsetDateTime createdAt,
            String requestedByName) {
    }
}
