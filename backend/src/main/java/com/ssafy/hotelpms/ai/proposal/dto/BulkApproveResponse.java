package com.ssafy.hotelpms.ai.proposal.dto;

import java.util.List;

public record BulkApproveResponse(int appliedCount, int failedCount, List<Result> results) {

    public record Result(long id, String status, String code, String message) {
    }
}
