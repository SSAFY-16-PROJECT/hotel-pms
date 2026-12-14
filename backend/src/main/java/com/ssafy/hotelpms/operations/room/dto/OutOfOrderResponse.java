package com.ssafy.hotelpms.operations.room.dto;

import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record OutOfOrderResponse(
        long id,
        long roomId,
        String roomNo,
        LocalDate startDate,
        LocalDate endDate,
        String reason,
        Long createdBy,
        OffsetDateTime createdAt,
        List<LocalDate> overbookingDates) {

    public static OutOfOrderResponse of(RoomOutOfOrder outOfOrder, Room room, List<LocalDate> overbookingDates) {
        return new OutOfOrderResponse(outOfOrder.getId(), room.getId(), room.getRoomNo(), outOfOrder.getStartDate(),
                outOfOrder.getEndDate(), outOfOrder.getReason(), outOfOrder.getCreatedBy(), outOfOrder.getCreatedAt(),
                overbookingDates);
    }
}
