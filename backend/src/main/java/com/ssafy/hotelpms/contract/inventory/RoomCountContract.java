package com.ssafy.hotelpms.contract.inventory;

import java.time.LocalDate;
import java.util.List;

public interface RoomCountContract {

    void reduceForOutOfOrder(OutOfOrderCommand command);

    void restoreForOutOfOrder(OutOfOrderCommand command);

    void changeRoomCount(RoomCountCommand command);

    List<RoomCount> findCounts(long roomTypeId, LocalDate from, LocalDate to);

    record OutOfOrderCommand(long roomTypeId, LocalDate startDate, LocalDate lastDate, long actorId) {
    }

    record RoomCountCommand(long roomTypeId, int delta, LocalDate businessDate, long actorId) {
    }

    record RoomCount(LocalDate stayDate, int roomCount, int outOfOrderCount, int soldCount) {
    }
}
