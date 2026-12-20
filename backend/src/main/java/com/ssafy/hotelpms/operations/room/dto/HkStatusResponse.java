package com.ssafy.hotelpms.operations.room.dto;

public record HkStatusResponse(long roomId, String roomNo, String hkStatus, TaskChange task) {

    public record TaskChange(long id, String status) {
    }
}
