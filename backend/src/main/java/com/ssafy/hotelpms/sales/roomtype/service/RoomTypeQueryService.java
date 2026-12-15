package com.ssafy.hotelpms.sales.roomtype.service;

import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RoomTypeQueryService implements RoomTypeQueryContract {

    private final RoomTypeRepository roomTypeRepository;

    @Override
    @Transactional(readOnly = true)
    public List<RoomTypeItem> findRoomTypes() {
        return roomTypeRepository.findAllByOrderByRankAsc().stream()
                .map(type -> new RoomTypeItem(type.getId(), type.getCode(), type.getNameKo(), type.getRank(),
                        type.getMaxOccupancy(), type.isOnSale()))
                .toList();
    }
}
