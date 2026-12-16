package com.ssafy.hotelpms.operations.folio.domain;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// 원장 계산 단일 지점: 조회·쓰기 공용(BR-06)
public final class FolioLedger {

    private final List<FolioItem> items;
    private final long balance;
    private final Set<Long> adjustedItemIds = new HashSet<>();
    private final Map<Long, Long> refundedByPayment = new HashMap<>();

    private FolioLedger(List<FolioItem> items) {
        this.items = List.copyOf(items);
        long sum = 0;
        for (FolioItem item : items) {
            sum += item.getAmount();
            if (item.getRefItemId() == null) {
                continue;
            }
            if (item.getItemType() == FolioItemType.ADJUSTMENT) {
                adjustedItemIds.add(item.getRefItemId());
            } else if (item.getItemType() == FolioItemType.REFUND) {
                refundedByPayment.merge(item.getRefItemId(), item.getAmount(), Long::sum);
            }
        }
        this.balance = sum;
    }

    // items: 영업일 순, 같은 날은 id 순
    public static FolioLedger of(List<FolioItem> items) {
        return new FolioLedger(items);
    }

    public long balance() {
        return balance;
    }

    public boolean isAdjusted(long itemId) {
        return adjustedItemIds.contains(itemId);
    }

    public long refundedAmount(long paymentItemId) {
        return refundedByPayment.getOrDefault(paymentItemId, 0L);
    }

    // 결제별 남은 환불 가능액: 전액 조정된 결제는 0
    public long refundable(FolioItem payment) {
        if (!payment.isPayment() || isAdjusted(payment.getId())) {
            return 0;
        }
        return Math.max(-payment.getAmount() - refundedAmount(payment.getId()), 0);
    }

    // 계약 환불의 원 결제: 남은 환불 가능액이 충분한 가장 이른 결제
    public Optional<FolioItem> firstRefundablePayment(long amount) {
        return items.stream()
                .filter(item -> refundable(item) >= amount)
                .findFirst();
    }
}
