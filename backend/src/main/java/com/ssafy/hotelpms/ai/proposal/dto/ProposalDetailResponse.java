package com.ssafy.hotelpms.ai.proposal.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.util.List;
import tools.jackson.databind.JsonNode;

// AP-05: AP-04 행의 모든 칸 + 아래
public record ProposalDetailResponse(
        @JsonUnwrapped ProposalItem item,
        JsonNode payload,
        JsonNode approvedPayload,
        String editable,
        Checks checks,
        List<Candidate> candidates,
        List<BatchItem> batch) {

    // 배정 조건. 객실 배정·객실 변경만
    public record Checks(List<String> passed, Cleaning cleaning, List<Overlap> overlaps) {
    }

    // 승인할 호실 청소가 남음("903 청소 필요(박미숙 2번째)")
    public record Cleaning(String roomNo, String hkStatus, String assigneeName, Integer seq) {
    }

    // 같은 호실을 후보로 둔 다른 PROPOSED 제안("204 최유나 후보")
    public record Overlap(String roomNo, long proposalId, String guestName) {
    }

    public record Candidate(
            int rank,
            long roomId,
            String roomNo,
            String roomTypeCode,
            List<String> matched,
            String readiness,
            boolean available) {
    }

    public record BatchItem(long id, String kind, String status, String title) {
    }
}
