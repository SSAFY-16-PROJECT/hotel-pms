package com.ssafy.hotelpms.operations.folio.domain;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

public final class FolioLedger {

    private final List<FolioItem> items;
    private final Map<Long, FolioItem> itemsById;
    private final long balance;
    private final Set<Long> adjustedItemIds = new HashSet<>();
    private final Map<Long, Long> refundedByPayment = new HashMap<>();

    private FolioLedger(List<FolioItem> items) {
        this.items = List.copyOf(items);
        this.itemsById = items.stream().collect(Collectors.toMap(FolioItem::getId, Function.identity()));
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

    public static FolioLedger of(List<FolioItem> items) {
        return new FolioLedger(items);
    }

    public List<FolioItem> items() {
        return items;
    }

    public Optional<FolioItem> find(long itemId) {
        return Optional.ofNullable(itemsById.get(itemId));
    }

    public long balance() {
        return balance;
    }

    public boolean isAdjusted(long itemId) {
        return adjustedItemIds.contains(itemId);
    }

    public boolean isAdjustable(FolioItem item) {
        if (isAdjusted(item.getId())) {
            return false;
        }
        return switch (item.getItemType()) {
            case INCIDENTAL, FEE -> true;
            case PAYMENT -> item.getCode() == FolioItemCode.PAYMENT && refundedAmount(item.getId()) == 0;
            case ADJUSTMENT -> item.getRefItemId() == null;
            case ROOM_CHARGE, REFUND -> false;
        };
    }

    public long refundedAmount(long paymentItemId) {
        return refundedByPayment.getOrDefault(paymentItemId, 0L);
    }

    public long refundable(FolioItem payment) {
        if (!payment.isPayment() || isAdjusted(payment.getId())) {
            return 0;
        }
        return Math.max(-payment.getAmount() - refundedAmount(payment.getId()), 0);
    }

    public Optional<FolioItem> firstRefundablePayment(long amount) {
        return items.stream()
                .filter(item -> refundable(item) >= amount)
                .findFirst();
    }

    public long prepaidTotal() {
        return -items.stream()
                .filter(item -> item.getCode() == FolioItemCode.PREPAID)
                .mapToLong(FolioItem::getAmount)
                .sum();
    }

    public Optional<PaymentMethod> firstPrepaidMethod() {
        return items.stream()
                .filter(item -> item.getCode() == FolioItemCode.PREPAID)
                .map(FolioItem::getMethod)
                .findFirst();
    }

    public boolean isRoomChargePosted(LocalDate stayDate) {
        return items.stream()
                .anyMatch(item -> item.getItemType() == FolioItemType.ROOM_CHARGE
                        && stayDate.equals(item.getStayDate()));
    }

    public Summary summary() {
        long roomCharges = 0;
        int roomChargeNights = 0;
        long incidentals = 0;
        long fees = 0;
        long payments = 0;
        long otherAdjustments = 0;
        for (FolioItem item : items) {
            switch (groupOf(item)) {
                case ROOM_CHARGE -> {
                    roomCharges += item.getAmount();
                    if (item.getItemType() == FolioItemType.ROOM_CHARGE) {
                        roomChargeNights++;
                    }
                }
                case INCIDENTAL -> incidentals += item.getAmount();
                case FEE -> fees += item.getAmount();
                case PAYMENT, REFUND -> payments += item.getAmount();
                case ADJUSTMENT -> otherAdjustments += item.getAmount();
            }
        }
        return new Summary(roomCharges, roomChargeNights, incidentals, fees, payments, otherAdjustments);
    }

    private FolioItemType groupOf(FolioItem item) {
        FolioItem current = item;
        while (current.getItemType() == FolioItemType.ADJUSTMENT && current.getRefItemId() != null) {
            FolioItem original = itemsById.get(current.getRefItemId());
            if (original == null) {
                break;
            }
            current = original;
        }
        return current.getItemType();
    }

    public record Summary(
            long roomCharges,
            int roomChargeNights,
            long incidentals,
            long fees,
            long payments,
            long otherAdjustments) {
    }
}
