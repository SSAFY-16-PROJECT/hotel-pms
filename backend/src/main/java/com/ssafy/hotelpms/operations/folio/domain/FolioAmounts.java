package com.ssafy.hotelpms.operations.folio.domain;

public record FolioAmounts(
        long balance,
        long unpostedAmount,
        long projectedBalance,
        long amountDue,
        long remainingPrepaid,
        long maxRefund) {

    public static FolioAmounts of(long balance, long unpostedAmount) {
        long projected = balance + unpostedAmount;
        return new FolioAmounts(balance, unpostedAmount, projected, Math.max(projected, 0),
                Math.max(-projected, 0), Math.max(-balance, 0));
    }
}
