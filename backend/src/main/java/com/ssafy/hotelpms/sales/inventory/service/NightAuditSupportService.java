package com.ssafy.hotelpms.sales.inventory.service;

import com.ssafy.hotelpms.channel.outbound.repository.OutboxJdbcRepository;
import com.ssafy.hotelpms.channel.overbooking.repository.OverbookingCaseJdbcRepository;
import com.ssafy.hotelpms.contract.nightaudit.NightAuditSupportContract;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.rate.repository.DailyRateJdbcRepository;
import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import com.ssafy.hotelpms.sales.roomtype.service.RoomTypeService;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NightAuditSupportService implements NightAuditSupportContract {

    private final OverbookingCaseJdbcRepository overbookingCaseJdbcRepository;
    private final RoomTypeRepository roomTypeRepository;
    private final InventoryJdbcRepository inventoryJdbcRepository;
    private final DailyRateJdbcRepository dailyRateJdbcRepository;
    private final OutboxJdbcRepository outboxJdbcRepository;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<ExpiredCase> expireOverbookings(LocalDate stayDate) {
        overbookingCaseJdbcRepository.recheckAllTypes(stayDate);
        return overbookingCaseJdbcRepository.expireOpen(stayDate);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void openNextDay(LocalDate closedDate) {
        LocalDate lastDate = closedDate.plusDays(RoomTypeService.OPEN_DAYS);
        for (RoomType type : roomTypeRepository.findAll()) {
            inventoryJdbcRepository.findLastDate(type.getId())
                    .filter(openedDate -> openedDate.isBefore(lastDate))
                    .ifPresent(openedDate -> {
                        dailyRateJdbcRepository.extendRates(type.getId(), openedDate, lastDate);
                        inventoryJdbcRepository.extendRows(type.getId(), openedDate, lastDate);
                    });
            outboxJdbcRepository.markAriBetween(type.getId(), closedDate, closedDate);
        }
    }
}
