package com.ssafy.hotelpms.ai.proposal.dto;

import java.util.List;

// AP-07. failedCount는 APPLY_FAILED, EXPIRED, 이미 처리됨, 없는 제안을 합한 수
public record BulkApproveResponse(int appliedCount, int failedCount, List<Result> results) {

    public record Result(long id, String status, String code, String message) {
    }
}
