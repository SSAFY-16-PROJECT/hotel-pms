package com.ssafy.hotelpms.ai.proposal.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

// AP-04 행. AP-05·AP-10 제안 카드도 같은 모양
public record ProposalItem(
        long id,
        String kind,
        String sourceFeature,
        UUID batchId,
        String status,
        boolean selectable,
        String targetType,
        Long targetId,
        LocalDate targetBusinessDate,
        String reason,
        ProposalDetail detail,
        boolean modified,
        String applyResult,
        String requestedByName,
        String reviewedByName,
        OffsetDateTime reviewedAt,
        OffsetDateTime createdAt,
        OffsetDateTime expiresAt) {
}
