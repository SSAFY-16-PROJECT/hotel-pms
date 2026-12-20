package com.ssafy.hotelpms.sales.reservation.dto;

import java.time.OffsetDateTime;

public record CancelQuoteResponse(
        long prepaidAmount,
        String prepaidMethod,
        String cancelPolicy,
        OffsetDateTime freeCancelDeadline,
        boolean deadlinePassed,
        long penaltyAmount,
        String penaltyBasis,
        long refundAmount,
        String refundMethod) {
}
