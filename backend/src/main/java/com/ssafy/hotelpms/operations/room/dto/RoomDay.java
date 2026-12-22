package com.ssafy.hotelpms.operations.room.dto;

import java.util.Map;

public record RoomDay(Map<Long, RoomArrival> arrivals, Map<Long, RoomStayer> stayers) {

    public RoomArrival arrivalOf(long roomId) {
        return arrivals.get(roomId);
    }

    public RoomStayer stayerOf(long roomId) {
        return stayers.get(roomId);
    }
}
