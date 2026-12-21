package com.ssafy.hotelpms.operations.folio.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "folio_item")
public class FolioItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long folioId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15, updatable = false)
    private FolioItemType itemType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 25, updatable = false)
    private FolioItemCode code;

    @Column(nullable = false, updatable = false)
    private long amount;

    @Enumerated(EnumType.STRING)
    @Column(length = 20, updatable = false)
    private PaymentMethod method;

    @Column(updatable = false)
    private LocalDate stayDate;

    @Column(nullable = false, updatable = false)
    private LocalDate businessDate;

    @Column(updatable = false)
    private Long refItemId;

    @Column(length = 200, updatable = false)
    private String description;

    @Column(nullable = false, updatable = false)
    private long createdBy;

    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    public static FolioItem roomCharge(long folioId, long amount, LocalDate businessDate, long createdBy) {
        requirePositive(amount);
        return create(folioId, FolioItemCode.ROOM, amount, null, businessDate, businessDate, null, null, createdBy);
    }

    // 예약 선결제: 받은 금액을 음수로 저장(FR-B7-05)
    public static FolioItem prepaid(long folioId, long amount, PaymentMethod method, LocalDate businessDate,
            long createdBy) {
        requirePositive(amount);
        return create(folioId, FolioItemCode.PREPAID, -amount, method, null, businessDate, null, null, createdBy);
    }

    public static FolioItem penalty(long folioId, FolioItemCode code, long amount, LocalDate businessDate,
            long createdBy) {
        if (code.getItemType() != FolioItemType.FEE) {
            throw new IllegalArgumentException("위약금 코드가 아닙니다: " + code);
        }
        requirePositive(amount);
        return create(folioId, code, amount, null, null, businessDate, null, null, createdBy);
    }

    // 부대 매출: INCIDENTAL 코드만(FR-B7-02)
    public static FolioItem incidental(long folioId, FolioItemCode code, long amount, String description,
            LocalDate businessDate, long createdBy) {
        if (code.getItemType() != FolioItemType.INCIDENTAL) {
            throw new IllegalArgumentException("부대 매출 코드가 아닙니다: " + code);
        }
        requirePositive(amount);
        return create(folioId, code, amount, null, null, businessDate, null, description, createdBy);
    }

    // 보상·할인: 원 항목 없는 음수 조정(D-46)
    public static FolioItem compensation(long folioId, long amount, String description, LocalDate businessDate,
            long createdBy) {
        requirePositive(amount);
        return create(folioId, FolioItemCode.ADJUSTMENT, -amount, null, null, businessDate, null, description,
                createdBy);
    }

    // 직접 받은 결제: 음수로 저장(FR-B7-04)
    public static FolioItem payment(long folioId, long amount, PaymentMethod method, String description,
            LocalDate businessDate, long createdBy) {
        requirePositive(amount);
        return create(folioId, FolioItemCode.PAYMENT, -amount, method, null, businessDate, null, description,
                createdBy);
    }

    // 되돌리기 조정: 원 항목의 반대 부호 전액, 부분 조정 없음(D-46)
    public static FolioItem reversal(long folioId, FolioItem original, String description, LocalDate businessDate,
            long createdBy) {
        return create(folioId, FolioItemCode.ADJUSTMENT, -original.amount, null, null, businessDate, original.id,
                description, createdBy);
    }

    // 환불: refItemId는 원 결제 항목, 없으면 null
    public static FolioItem refund(long folioId, long amount, PaymentMethod method, Long refItemId,
            String description, LocalDate businessDate, long createdBy) {
        requirePositive(amount);
        return create(folioId, FolioItemCode.REFUND, amount, method, null, businessDate, refItemId, description,
                createdBy);
    }

    public boolean isPayment() {
        return itemType == FolioItemType.PAYMENT;
    }

    private static FolioItem create(long folioId, FolioItemCode code, long amount, PaymentMethod method,
            LocalDate stayDate, LocalDate businessDate, Long refItemId, String description, long createdBy) {
        FolioItem item = new FolioItem();
        item.folioId = folioId;
        item.itemType = code.getItemType();
        item.code = code;
        item.amount = amount;
        item.method = method;
        item.stayDate = stayDate;
        item.businessDate = businessDate;
        item.refItemId = refItemId;
        item.description = description;
        item.createdBy = createdBy;
        item.createdAt = OffsetDateTime.now();
        return item;
    }

    // 0 이하 금액: 호출 쪽 계산 오류
    private static void requirePositive(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("금액은 0보다 커야 합니다: " + amount);
        }
    }
}
