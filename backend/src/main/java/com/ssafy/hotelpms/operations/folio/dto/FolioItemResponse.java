package com.ssafy.hotelpms.operations.folio.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;

// OP-15 items[] 한 행(OP-16~19 응답 공용)
public record FolioItemResponse(
        long itemId,
        String itemType,
        String code,
        long amount,
        String method,
        LocalDate stayDate,
        LocalDate businessDate,
        Long refItemId,
        String description,
        String createdByName,
        OffsetDateTime createdAt,
        boolean adjusted,
        boolean adjustable,
        Long refundedAmount,
        Long refundable) {
}
