package com.ssafy.hotelpms.contract.query;

import java.util.List;

public interface RoomTypeQueryContract {

    List<RoomTypeItem> findRoomTypes();

    record RoomTypeItem(long id, String code, String nameKo, int rank, int maxOccupancy, boolean onSale) {
    }
}
