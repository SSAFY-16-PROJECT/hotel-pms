package com.ssafy.hotelpms.operations.room.domain;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;

public enum RoomFeature {
    HIGH_FLOOR,
    LOW_FLOOR,
    NEAR_ELEVATOR,
    FAR_ELEVATOR,
    CORNER,
    AWAY_FROM_ROAD,
    CITY_VIEW,
    BATHTUB;

    public static boolean isKnown(String code) {
        return Arrays.stream(values()).anyMatch(feature -> feature.name().equals(code));
    }

    public static boolean hasConflict(Collection<String> codes) {
        return codes.containsAll(List.of(HIGH_FLOOR.name(), LOW_FLOOR.name()))
                || codes.containsAll(List.of(NEAR_ELEVATOR.name(), FAR_ELEVATOR.name()));
    }
}
