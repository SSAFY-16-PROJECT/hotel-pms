package com.ssafy.hotelpms.operations.folio.dto;

// OP-05 folio: 폴리오 요약
public record FolioBrief(
        long folioId,
        String status,
        long balance,
        long amountDue,
        long prepaidAmount,
        String prepaidMethod,
        Long preauthAmount,
        long preauthUsed) {
}
