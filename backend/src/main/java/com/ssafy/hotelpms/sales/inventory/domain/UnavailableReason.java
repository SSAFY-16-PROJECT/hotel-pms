package com.ssafy.hotelpms.sales.inventory.domain;

public enum UnavailableReason {
    OCCUPANCY_EXCEEDED,
    STOP_SELL,
    MIN_STAY,
    SOLD_OUT;

    public String label(int minStay) {
        return switch (this) {
            case OCCUPANCY_EXCEEDED -> "인원 초과";
            case STOP_SELL -> "판매 중지";
            case MIN_STAY -> "최소 " + minStay + "박";
            case SOLD_OUT -> "판매 불가";
        };
    }
}
