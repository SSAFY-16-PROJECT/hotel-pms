package com.ssafy.hotelpms.operations.room.dto;

import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import java.time.LocalDate;
import java.util.List;

public record RoomResponse(
        long id,
        String roomNo,
        int floor,
        long roomTypeId,
        String roomTypeCode,
        List<String> features,
        String memo,
        boolean active,
        HkStatus hkStatus,
        OutOfOrderSummary outOfOrder,
        boolean hasFutureAssignment,
        boolean hasFutureOutOfOrder,
        int version) {

    public static RoomResponse of(Room room, String roomTypeCode, RoomOutOfOrder outOfOrder,
            boolean hasFutureAssignment) {
        return new RoomResponse(
                room.getId(),
                room.getRoomNo(),
                room.getFloor(),
                room.getRoomTypeId(),
                roomTypeCode,
                room.getFeatures(),
                room.getMemo(),
                room.isActive(),
                room.getHkStatus(),
                outOfOrder == null ? null : OutOfOrderSummary.from(outOfOrder),
                hasFutureAssignment,
                outOfOrder != null,
                room.getVersion());
    }

    public record OutOfOrderSummary(long id, LocalDate startDate, LocalDate endDate, String reason) {

        public static OutOfOrderSummary from(RoomOutOfOrder outOfOrder) {
            return new OutOfOrderSummary(
                    outOfOrder.getId(), outOfOrder.getStartDate(), outOfOrder.getEndDate(), outOfOrder.getReason());
        }
    }
}
