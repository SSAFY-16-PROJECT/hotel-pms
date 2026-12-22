package com.ssafy.hotelpms.operations.assignment.domain;

public enum TypeChange {
    NONE,
    UPGRADE,
    REVERT;

    public static TypeChange of(long roomTypeId, long currentTypeId, long bookedTypeId) {
        if (roomTypeId == currentTypeId) {
            return NONE;
        }
        return roomTypeId == bookedTypeId ? REVERT : UPGRADE;
    }
}
