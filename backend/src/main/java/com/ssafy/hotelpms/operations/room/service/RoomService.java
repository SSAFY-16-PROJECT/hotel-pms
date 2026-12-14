package com.ssafy.hotelpms.operations.room.service;

import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import com.ssafy.hotelpms.operations.room.dto.RoomResponse;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RoomService {

    private final RoomRepository roomRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final HotelSettingService hotelSettingService;

    @Transactional(readOnly = true)
    public List<RoomResponse> findRooms() {
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();

        Map<Long, String> typeCodes = roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, RoomTypeItem::code));

        Map<Long, RoomOutOfOrder> earliestOutOfOrder = new HashMap<>();
        for (RoomOutOfOrder outOfOrder : roomOutOfOrderRepository.findCurrentOrUpcoming(businessDate)) {
            earliestOutOfOrder.putIfAbsent(outOfOrder.getRoomId(), outOfOrder);
        }

        Set<Long> assignedRoomIds = new HashSet<>(roomRepository.findRoomIdsWithFutureAssignment(businessDate));

        return roomRepository.findAllByOrderByFloorDescRoomNoAsc().stream()
                .map(room -> RoomResponse.of(
                        room,
                        typeCodes.get(room.getRoomTypeId()),
                        earliestOutOfOrder.get(room.getId()),
                        assignedRoomIds.contains(room.getId())))
                .toList();
    }
}
