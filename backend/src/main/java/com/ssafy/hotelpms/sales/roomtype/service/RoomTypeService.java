package com.ssafy.hotelpms.sales.roomtype.service;

import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.roomtype.dto.RoomTypeResponse;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RoomTypeService {

    private final RoomTypeRepository roomTypeRepository;
    private final InventoryJdbcRepository inventoryJdbcRepository;
    private final HotelSettingService hotelSettingService;

    @Transactional(readOnly = true)
    public List<RoomTypeResponse> findRoomTypes() {
        Map<Long, Integer> roomCounts = inventoryJdbcRepository.findRoomCounts(businessDate());
        return roomTypeRepository.findAllByOrderByRankAsc().stream()
                .map(type -> RoomTypeResponse.of(type, roomCounts.getOrDefault(type.getId(), 0)))
                .toList();
    }

    private LocalDate businessDate() {
        return hotelSettingService.get().currentBusinessDate();
    }
}
