package com.ssafy.hotelpms.ai.proposal.dto;

import java.util.List;

// AP-08. skipped: 거절하지 못한 건(I001 이미 처리됨, I002 만료, C003 없음)
public record RejectResponse(int rejectedCount, List<Skipped> skipped) {

    public record Skipped(long id, String status, String code) {
    }
}
