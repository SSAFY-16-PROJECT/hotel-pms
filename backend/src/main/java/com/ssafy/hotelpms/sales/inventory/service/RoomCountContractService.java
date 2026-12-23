package com.ssafy.hotelpms.sales.inventory.service;

import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.OutOfOrderCommand;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCount;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCountCommand;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository.InventoryRow;
import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class RoomCountContractService {

    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("M/d");

    private final InventoryJdbcRepository inventoryJdbcRepository;
    private final RoomTypeRepository roomTypeRepository;

    public void reduceForOutOfOrder(OutOfOrderCommand command) {
        changeOutOfOrder(command, 1);
    }

    public void restoreForOutOfOrder(OutOfOrderCommand command) {
        changeOutOfOrder(command, -1);
    }

    public void changeRoomCount(RoomCountCommand command) {
        if (command.delta() == 0) {
            return;
        }
        List<InventoryRow> rows = inventoryJdbcRepository.lockRowsFrom(command.roomTypeId(), command.businessDate());
        List<LocalDate> blocked = command.delta() > 0 ? List.of() : rows.stream()
                .filter(row -> row.roomCount() + command.delta() - row.outOfOrderCount() < row.soldCount()
                        || row.roomCount() + command.delta() < row.outOfOrderCount())
                .map(InventoryRow::date)
                .toList();
        if (!blocked.isEmpty()) {
            String code = roomTypeRepository.findById(command.roomTypeId()).map(RoomType::getCode).orElse("");
            throw new CustomException(SalesErrorCode.SOLD_OUT,
                    "%s %s가 모두 팔려 바꿀 수 없습니다".formatted(blocked.getFirst().format(MONTH_DAY), code),
                    Map.of("roomTypeCode", code, "dates", blocked));
        }
        inventoryJdbcRepository.addRoomCount(command.roomTypeId(), command.businessDate(), command.delta());
    }

    @Transactional(readOnly = true)
    public List<RoomCount> findCounts(long roomTypeId, LocalDate from, LocalDate to) {
        return inventoryJdbcRepository.findRows(roomTypeId, from, to).stream()
                .map(row -> new RoomCount(row.date(), row.roomCount(), row.outOfOrderCount(), row.soldCount()))
                .toList();
    }

    private void changeOutOfOrder(OutOfOrderCommand command, int delta) {
        List<LocalDate> dates = command.startDate().datesUntil(command.lastDate().plusDays(1)).toList();
        inventoryJdbcRepository.lockRows(command.roomTypeId(), dates);
        inventoryJdbcRepository.addOutOfOrder(command.roomTypeId(), command.startDate(), command.lastDate(), delta);
    }
}
