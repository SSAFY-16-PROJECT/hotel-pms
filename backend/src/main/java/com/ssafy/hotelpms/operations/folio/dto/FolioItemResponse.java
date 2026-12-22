package com.ssafy.hotelpms.operations.folio.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;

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
