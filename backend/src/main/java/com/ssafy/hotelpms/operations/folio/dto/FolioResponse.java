package com.ssafy.hotelpms.operations.folio.dto;

import java.util.List;

// OP-15 응답
public record FolioResponse(
        long folioId,
        long reservationId,
        String reservationStatus,
        String status,
        long balance,
        List<UnpostedNight> unpostedNights,
        long unpostedAmount,
        long projectedBalance,
        long amountDue,
        long remainingPrepaid,
        long maxRefund,
        Long preauthAmount,
        long preauthUsed,
        FolioSummaryResponse summary,
        List<FolioItemResponse> items,
        boolean nightAuditRunning) {
}
