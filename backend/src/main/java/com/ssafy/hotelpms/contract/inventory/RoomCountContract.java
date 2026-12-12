package com.ssafy.hotelpms.contract.inventory;

import java.time.LocalDate;

public interface RoomCountContract {

    void reduceForOutOfOrder(OutOfOrderCommand command);

    void restoreForOutOfOrder(OutOfOrderCommand command);

    void changeRoomCount(RoomCountCommand command);

    record OutOfOrderCommand(long roomTypeId, LocalDate startDate, LocalDate lastDate, long actorId) {
    }

    record RoomCountCommand(long roomTypeId, int delta, LocalDate businessDate, long actorId) {
    }
}
