package com.ssafy.hotelpms.operations.room.domain;

public enum HkStatus {
    DIRTY,
    CLEANING,
    CLEAN,
    INSPECTED;

    public boolean isReady() {
        return this == CLEAN || this == INSPECTED;
    }
}
