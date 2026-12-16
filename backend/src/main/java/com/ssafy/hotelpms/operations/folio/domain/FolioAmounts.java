package com.ssafy.hotelpms.operations.folio.domain;

// 화면 금액: 원장 잔액 + 미전기 객실료(OP-15, OP-04·05 공용)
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
