package com.ssafy.hotelpms.ai.proposal.dto;

import java.util.List;

public record RejectResponse(int rejectedCount, List<Skipped> skipped) {

    public record Skipped(long id, String status, String code) {
    }
}
