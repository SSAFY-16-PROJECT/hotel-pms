package com.ssafy.hotelpms.operations.room.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ssafy.hotelpms.operations.room.dto.RoomResponse.OutOfOrderSummary;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record RoomStatusResponse(
        LocalDate businessDate,
        OffsetDateTime asOf,
        int totalRooms,
        int sellableRooms,
        Counts counts,
        int unassignedTaskCount,
        int activeHousekeeperCount,
        List<StaffItem> staff,
        List<RoomTile> rooms) {

    public record Counts(
            int all,
            int arrivalNotReady,
            int lateDeparture,
            int needsCleaning,
            int outOfOrder,
            @JsonProperty("VI") int vi,
            @JsonProperty("VC") int vc,
            @JsonProperty("VD") int vd,
            @JsonProperty("OC") int oc,
            @JsonProperty("OD") int od,
            @JsonProperty("OOO") int ooo) {
    }

    public record StaffItem(long userId, String name, int remainingCount) {
    }

    public record RoomTile(
            long id,
            String roomNo,
            int floor,
            long roomTypeId,
            String roomTypeCode,
            String hkStatus,
            String statusCode,
            List<String> features,
            String memo,
            boolean arrivalNotReady,
            boolean lateDeparture,
            OutOfOrderSummary outOfOrder,
            RoomArrival arrival,
            RoomStayer inHouse,
            TaskItem task) {
    }

    public record TaskItem(
            long id,
            String taskType,
            String status,
            Long assigneeId,
            String assigneeName,
            OffsetDateTime startedAt) {
    }
}
