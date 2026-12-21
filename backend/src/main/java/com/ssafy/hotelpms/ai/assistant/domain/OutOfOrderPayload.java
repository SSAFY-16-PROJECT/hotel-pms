package com.ssafy.hotelpms.ai.assistant.domain;

import java.time.LocalDate;
import java.util.List;

public record OutOfOrderPayload(
        long roomId,
        String roomNo,
        String roomTypeCode,
        LocalDate startDate,
        LocalDate endDate,
        String outReason,
        List<AffectedReservation> affectedReservations,
        List<InventoryImpact> inventoryImpact,
        List<LocalDate> overbookingDates,
        long requestedBy) {

    public record AffectedReservation(long reservationId, String reservationNo, String status,
            Long roomMoveProposalId) {
    }

    public record InventoryImpact(LocalDate date, String roomTypeCode, int delta) {
    }
}
