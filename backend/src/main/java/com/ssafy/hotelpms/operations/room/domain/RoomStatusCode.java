package com.ssafy.hotelpms.operations.room.domain;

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
