package com.ssafy.hotelpms.operations.folio;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.operations.folio.domain.FolioItem;
import com.ssafy.hotelpms.operations.folio.domain.FolioItemCode;
import com.ssafy.hotelpms.operations.folio.domain.FolioItemLabels;
import com.ssafy.hotelpms.operations.folio.domain.PaymentMethod;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class FolioItemLabelsTest {

    private static final LocalDate DEC_04 = LocalDate.parse("2026-12-04");

    @Test
    @DisplayName("부대 매출: 이름 (설명), 설명이 이름과 같거나 없으면 이름만")
    void incidental_withDescription() {
        assertThat(label(FolioItem.incidental(1, FolioItemCode.MINIBAR, 12000, "맥주 2", DEC_04, 1)))
                .isEqualTo("미니바 (맥주 2)");
        assertThat(label(FolioItem.incidental(1, FolioItemCode.EARLY_CHECKIN, 30000, "얼리 체크인", DEC_04, 1)))
                .isEqualTo("얼리 체크인");
        assertThat(label(FolioItem.incidental(1, FolioItemCode.OTHER, 5000, null, DEC_04, 1))).isEqualTo("기타");
    }

    @Test
    @DisplayName("결제·환불: 종류 · 수단, 위약금은 종류 이름, 보상·할인은 조정 · 사유")
    void paymentFeeAdjustment_labels() {
        assertThat(label(FolioItem.prepaid(1, 507000, PaymentMethod.OTA_PREPAID, DEC_04, 1)))
                .isEqualTo("예약 선결제 · OTA 선결제");
        assertThat(label(FolioItem.payment(1, 12000, PaymentMethod.CASH, null, DEC_04, 1))).isEqualTo("결제 · 현금");
        assertThat(label(FolioItem.refund(1, 10000, PaymentMethod.BANK_TRANSFER, null, null, DEC_04, 1)))
                .isEqualTo("환불 · 계좌이체");
        assertThat(label(FolioItem.penalty(1, FolioItemCode.EARLY_DEPARTURE_FEE, 169000, DEC_04, 1)))
                .isEqualTo("조기 퇴실 위약금");
        assertThat(label(FolioItem.compensation(1, 20000, "객실 불편 보상", DEC_04, 1)))
                .isEqualTo("조정 · 객실 불편 보상");
    }

    private static String label(FolioItem item) {
        return FolioItemLabels.of(item);
    }
}
