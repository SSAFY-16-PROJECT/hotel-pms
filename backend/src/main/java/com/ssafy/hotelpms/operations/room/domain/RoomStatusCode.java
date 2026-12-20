package com.ssafy.hotelpms.operations.room.domain;

// 상태 정의 > 호실 청소의 화면 코드. 고장이 다른 코드보다 먼저
public enum RoomStatusCode {
    VI,
    VC,
    VD,
    OC,
    OD,
    OOO;

    public static RoomStatusCode of(boolean isOutOfOrder, boolean isOccupied, HkStatus hkStatus) {
        if (isOutOfOrder) {
            return OOO;
        }
        if (isOccupied) {
            return hkStatus.isReady() ? OC : OD;
        }
        return switch (hkStatus) {
            case INSPECTED -> VI;
            case CLEAN -> VC;
            case DIRTY, CLEANING -> VD;
        };
    }
}
