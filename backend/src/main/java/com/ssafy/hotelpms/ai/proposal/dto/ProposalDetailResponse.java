package com.ssafy.hotelpms.ai.proposal.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.util.List;
import tools.jackson.databind.JsonNode;

public record ProposalDetailResponse(
        @JsonUnwrapped ProposalItem item,
        JsonNode payload,
        JsonNode approvedPayload,
        String editable,
        Checks checks,
        List<Candidate> candidates,
        List<BatchItem> batch) {

    public record Checks(List<String> passed, Cleaning cleaning, List<Overlap> overlaps) {
    }

    public record Cleaning(String roomNo, String hkStatus, String assigneeName, Integer seq) {
    }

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
