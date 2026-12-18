package com.ssafy.hotelpms.operations.folio.domain;

import java.time.format.DateTimeFormatter;

// 영수증 내용 글자(OP-20): 객실료 "12.01 객실료", 부대 매출 "미니바 (맥주 2)", 결제 "결제 · 카드"
public final class FolioItemLabels {

    private static final DateTimeFormatter STAY_DATE = DateTimeFormatter.ofPattern("MM.dd");

    private FolioItemLabels() {
    }

    public static String of(FolioItem item) {
        String description = item.getDescription();
        return switch (item.getCode()) {
            case ROOM -> item.getStayDate().format(STAY_DATE) + " 객실료";
            case EARLY_CHECKIN -> withDescription("얼리 체크인", description);
            case MINIBAR -> withDescription("미니바", description);
            case RESTAURANT -> withDescription("레스토랑", description);
            case LAUNDRY -> withDescription("세탁", description);
            case OTHER -> withDescription("기타", description);
            case CANCEL_FEE -> "취소 위약금";
            case NO_SHOW_FEE -> "노쇼 위약금";
            case EARLY_DEPARTURE_FEE -> "조기 퇴실 위약금";
            case PREPAID -> "예약 선결제 · " + methodOf(item.getMethod());
            case PAYMENT -> "결제 · " + methodOf(item.getMethod());
            case REFUND -> "환불 · " + methodOf(item.getMethod());
            case ADJUSTMENT -> description == null ? "조정" : "조정 · " + description;
        };
    }

    private static String withDescription(String label, String description) {
        return description == null || description.equals(label) ? label : label + " (" + description + ")";
    }

    private static String methodOf(PaymentMethod method) {
        return switch (method) {
            case CASH -> "현금";
            case CARD -> "카드";
            case BANK_TRANSFER -> "계좌이체";
            case OTA_PREPAID -> "OTA 선결제";
        };
    }
}
