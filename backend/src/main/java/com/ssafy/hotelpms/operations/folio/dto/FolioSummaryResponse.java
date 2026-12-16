package com.ssafy.hotelpms.operations.folio.dto;

import com.ssafy.hotelpms.operations.folio.domain.FolioLedger.Summary;

public record FolioSummaryResponse(
        long roomCharges,
        int roomChargeNights,
        long incidentals,
        long fees,
        long payments,
        long otherAdjustments) {

    public static FolioSummaryResponse from(Summary summary) {
        return new FolioSummaryResponse(summary.roomCharges(), summary.roomChargeNights(), summary.incidentals(),
                summary.fees(), summary.payments(), summary.otherAdjustments());
    }
}
