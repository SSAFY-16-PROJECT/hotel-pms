package com.ssafy.hotelpms.sales.reservation.domain;

import com.ssafy.hotelpms.sales.rate.domain.CancelPolicy;

public record CancelSettlement(long paidAmount, long penaltyAmount, PenaltyBasis penaltyBasis, long refundAmount) {

    public enum PenaltyBasis {
        NONE,
        FIRST_NIGHT,
        FULL
    }

    public static CancelSettlement of(CancelPolicy policy, boolean deadlinePassed, boolean hotelFault, long paidAmount,
            long firstNightAmount) {
        long paid = Math.max(paidAmount, 0);
        if (hotelFault) {
            return new CancelSettlement(paid, 0, PenaltyBasis.NONE, paid);
        }
        if (policy == CancelPolicy.NON_REFUNDABLE) {
            return new CancelSettlement(paid, paid, PenaltyBasis.FULL, 0);
        }
        if (!deadlinePassed) {
            return new CancelSettlement(paid, 0, PenaltyBasis.NONE, paid);
        }
        long penalty = Math.min(firstNightAmount, paid);
        return new CancelSettlement(paid, penalty, PenaltyBasis.FIRST_NIGHT, paid - penalty);
    }
}
