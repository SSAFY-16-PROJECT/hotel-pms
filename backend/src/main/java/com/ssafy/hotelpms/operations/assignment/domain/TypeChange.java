package com.ssafy.hotelpms.operations.assignment.domain;

// 도착 전 예약 타입은 배정 호실 타입을 따름(FR-B4-02, D-34)
public enum TypeChange {
    NONE,
    UPGRADE,
    REVERT;

    // 하위 타입은 호출 전에 거부. 처음 예약한 타입이 아닌 다른 타입이면 상위 타입
    public static TypeChange of(long roomTypeId, long currentTypeId, long bookedTypeId) {
        if (roomTypeId == currentTypeId) {
            return NONE;
        }
        return roomTypeId == bookedTypeId ? REVERT : UPGRADE;
    }
}
