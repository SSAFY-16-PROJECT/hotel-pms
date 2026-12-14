package com.ssafy.hotelpms.operations.room.dto;

import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import java.time.LocalDate;
import java.time.OffsetDateTime;

public record OutOfOrderReleaseResponse(
        long id,
        long roomId,
        String roomNo,
        LocalDate startDate,
        LocalDate endDate,
        OffsetDateTime releasedAt,
        LocalDate restoredFrom,
        LocalDate restoredTo,
        HkStatus hkStatus) {

    public static OutOfOrderReleaseResponse of(RoomOutOfOrder outOfOrder, Room room, LocalDate restoredFrom,
            LocalDate restoredTo) {
        return new OutOfOrderReleaseResponse(outOfOrder.getId(), room.getId(), room.getRoomNo(),
                outOfOrder.getStartDate(), outOfOrder.getEndDate(), outOfOrder.getReleasedAt(), restoredFrom,
                restoredTo, room.getHkStatus());
    }
}
