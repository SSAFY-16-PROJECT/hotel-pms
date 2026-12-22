package com.ssafy.hotelpms.operations.folio.dto;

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
