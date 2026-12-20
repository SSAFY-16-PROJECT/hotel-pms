package com.ssafy.hotelpms.operations.room.dto;

import java.util.Map;

// 영업일 하루의 호실별 오늘 도착·투숙 중
public record RoomDay(Map<Long, RoomArrival> arrivals, Map<Long, RoomStayer> stayers) {

    public RoomArrival arrivalOf(long roomId) {
        return arrivals.get(roomId);
    }

    public RoomStayer stayerOf(long roomId) {
        return stayers.get(roomId);
    }
}
