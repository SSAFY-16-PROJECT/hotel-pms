package com.ssafy.hotelpms.operations.folio;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.operations.folio.domain.FolioAmounts;
import com.ssafy.hotelpms.operations.folio.domain.FolioItem;
import com.ssafy.hotelpms.operations.folio.domain.FolioItemCode;
import com.ssafy.hotelpms.operations.folio.domain.FolioLedger;
import com.ssafy.hotelpms.operations.folio.domain.FolioLedger.Summary;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.test.util.ReflectionTestUtils;

class FolioLedgerTest {

    private static final LocalDate DEC_03 = LocalDate.parse("2026-12-03");

    private final FolioItem prepaid = item(1, FolioItemCode.PREPAID, -630000, null);
    private final FolioItem roomCharge = item(2, FolioItemCode.ROOM, 210000, null);
    private final FolioItem minibar = item(3, FolioItemCode.MINIBAR, 18000, null);
    private final FolioItem wrongMinibar = item(4, FolioItemCode.MINIBAR, 12000, null);
    private final FolioItem minibarReversal = item(5, FolioItemCode.ADJUSTMENT, -12000, 4L);
    private final FolioItem compensation = item(6, FolioItemCode.ADJUSTMENT, -20000, null);
    private final FolioItem payment = item(7, FolioItemCode.PAYMENT, -50000, null);
    private final FolioItem refund = item(8, FolioItemCode.REFUND, 20000, 7L);
    private final FolioItem fee = item(9, FolioItemCode.CANCEL_FEE, 30000, null);
    private final FolioItem feeWaiver = item(10, FolioItemCode.ADJUSTMENT, -30000, 9L);

    private final FolioLedger ledger = FolioLedger.of(List.of(prepaid, roomCharge, minibar, wrongMinibar,
            minibarReversal, compensation, payment, refund, fee, feeWaiver));

    @Test
    @DisplayName("잔액: 항목 합계")
    void balance_sumsAllItems() {
        assertThat(ledger.balance()).isEqualTo(-630000 + 210000 + 18000 - 20000 - 50000 + 20000);
    }

    @Test
    @DisplayName("요약: 되돌리기 조정은 원 항목 쪽, 원 항목 없는 조정은 기타 조정")
    void summary_groupsReversalsWithOriginal() {
        Summary summary = ledger.summary();

        assertThat(summary.roomCharges()).isEqualTo(210000);
        assertThat(summary.roomChargeNights()).isEqualTo(1);
        assertThat(summary.incidentals()).isEqualTo(18000);
        assertThat(summary.fees()).isZero();
        assertThat(summary.payments()).isEqualTo(-630000 - 50000 + 20000);
        assertThat(summary.otherAdjustments()).isEqualTo(-20000);
    }

    @Test
    @DisplayName("보상·할인을 되돌린 조정도 기타 조정")
    void summary_compensationReversal_countsAsOtherAdjustment() {
        FolioItem reversal = item(11, FolioItemCode.ADJUSTMENT, 20000, 6L);
        FolioLedger withReversal = FolioLedger.of(List.of(compensation, reversal));

        assertThat(withReversal.summary().otherAdjustments()).isZero();
        assertThat(withReversal.isAdjustable(compensation)).isFalse();
    }

    @Test
    @DisplayName("조정 대상: 부대 매출·위약금·직접 결제·보상, 조정된 항목, 환불한 결제, 객실료·선결제·환불·되돌리기 제외")
    void isAdjustable_followsRules() {
        assertThat(ledger.isAdjustable(minibar)).isTrue();
        assertThat(ledger.isAdjustable(compensation)).isTrue();
        assertThat(ledger.isAdjustable(payment)).isFalse();
        assertThat(FolioLedger.of(List.of(payment)).isAdjustable(payment)).isTrue();
        assertThat(ledger.isAdjustable(wrongMinibar)).isFalse();
        assertThat(ledger.isAdjustable(fee)).isFalse();
        assertThat(ledger.isAdjustable(roomCharge)).isFalse();
        assertThat(ledger.isAdjustable(prepaid)).isFalse();
        assertThat(ledger.isAdjustable(refund)).isFalse();
        assertThat(ledger.isAdjustable(minibarReversal)).isFalse();
        assertThat(ledger.isAdjusted(wrongMinibar.getId())).isTrue();
    }

    @Test
    @DisplayName("환불 가능액: 결제 금액 − 이미 환불한 금액, 조정된 결제는 0")
    void refundable_subtractsRefunds() {
        FolioItem adjustedPayment = item(12, FolioItemCode.PAYMENT, -10000, null);
        FolioItem paymentReversal = item(13, FolioItemCode.ADJUSTMENT, 10000, 12L);
        FolioLedger withReversal = FolioLedger.of(List.of(payment, refund, adjustedPayment, paymentReversal));

        assertThat(withReversal.refundedAmount(payment.getId())).isEqualTo(20000);
        assertThat(withReversal.refundable(payment)).isEqualTo(30000);
        assertThat(withReversal.refundable(adjustedPayment)).isZero();
        assertThat(withReversal.refundable(minibar)).isZero();
    }

    @Test
    @DisplayName("객실료 전기 여부: 같은 숙박일의 ROOM_CHARGE")
    void isRoomChargePosted_matchesStayDate() {
        assertThat(ledger.isRoomChargePosted(DEC_03)).isTrue();
        assertThat(ledger.isRoomChargePosted(DEC_03.plusDays(1))).isFalse();
    }

    @Test
    @DisplayName("화면 금액: 받을 금액은 미전기 포함 예상 잔액, 환불 한도는 원장 잔액 기준")
    void folioAmounts_fromBalanceAndUnposted() {
        assertThat(FolioAmounts.of(-192000, 210000))
                .isEqualTo(new FolioAmounts(-192000, 210000, 18000, 18000, 0, 192000));
        assertThat(FolioAmounts.of(-500, 0))
                .isEqualTo(new FolioAmounts(-500, 0, -500, 0, 500, 500));
        assertThat(FolioAmounts.of(30000, 0))
                .isEqualTo(new FolioAmounts(30000, 0, 30000, 30000, 0, 0));
    }

    // 저장된 항목 흉내: id 포함
    private static FolioItem item(long id, FolioItemCode code, long amount, Long refItemId) {
        FolioItem item = BeanUtils.instantiateClass(FolioItem.class);
        ReflectionTestUtils.setField(item, "id", id);
        ReflectionTestUtils.setField(item, "itemType", code.getItemType());
        ReflectionTestUtils.setField(item, "code", code);
        ReflectionTestUtils.setField(item, "amount", amount);
        ReflectionTestUtils.setField(item, "refItemId", refItemId);
        ReflectionTestUtils.setField(item, "stayDate", code == FolioItemCode.ROOM ? DEC_03 : null);
        return item;
    }
}
