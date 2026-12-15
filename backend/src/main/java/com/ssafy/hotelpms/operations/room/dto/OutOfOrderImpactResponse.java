package com.ssafy.hotelpms.operations.room.dto;

import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCount;
import java.time.LocalDate;
import java.util.List;

public record OutOfOrderImpactResponse(
        long roomId,
        String roomNo,
        int floor,
        long roomTypeId,
        String roomTypeCode,
        String roomTypeName,
        LocalDate startDate,
        LocalDate endDate,
        List<ImpactDay> days,
        List<LocalDate> overbookingDates,
        List<AssignedReservation> assignedReservations,
        boolean canRegister) {

    public static ImpactDay impactOf(RoomCount count) {
        int actualRoomsAfter = count.roomCount() - count.outOfOrderCount() - 1;
        return new ImpactDay(count.stayDate(), count.roomCount(), count.outOfOrderCount(), count.soldCount(),
                actualRoomsAfter, Math.max(0, count.soldCount() - actualRoomsAfter));
    }

    public record ImpactDay(
            LocalDate stayDate,
            int roomCount,
            int outOfOrderCount,
            int soldCount,
            int actualRoomsAfter,
            int overAfter) {
    }
}
