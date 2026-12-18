package com.ssafy.hotelpms.sales.inventory.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.sales.inventory.domain.Weekday;
import com.ssafy.hotelpms.sales.inventory.dto.InventoryUpdateResponse;
import com.ssafy.hotelpms.sales.inventory.dto.MinStayRequest;
import com.ssafy.hotelpms.sales.inventory.dto.StopSellRequest;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository.InventoryRow;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InventoryCommandService {

    private static final String AUDIT_TARGET = "INVENTORY";

    private final RoomTypeRepository roomTypeRepository;
    private final InventoryJdbcRepository inventoryJdbcRepository;
    private final HotelSettingService hotelSettingService;
    private final AuditLogService auditLogService;

    @Transactional
    public InventoryUpdateResponse updateStopSell(long actorId, StopSellRequest request) {
        return update(actorId, request.roomTypeId(), request.from(), request.to(), request.weekdays(),
                "stopSell", InventoryRow::stopSell, request.stopSell(),
                (dates, value) -> inventoryJdbcRepository.updateStopSell(request.roomTypeId(), dates, value));
    }

    @Transactional
    public InventoryUpdateResponse updateMinStay(long actorId, MinStayRequest request) {
        return update(actorId, request.roomTypeId(), request.from(), request.to(), request.weekdays(),
                "minStay", InventoryRow::minStay, request.minStay(),
                (dates, value) -> inventoryJdbcRepository.updateMinStay(request.roomTypeId(), dates, value));
    }

    private <T> InventoryUpdateResponse update(long actorId, long roomTypeId, LocalDate from, LocalDate to,
            Set<Weekday> weekdays, String field, Function<InventoryRow, T> current, T value,
            BiConsumer<List<LocalDate>, T> writer) {
        if (!roomTypeRepository.existsById(roomTypeId)) {
            throw new CustomException(CommonErrorCode.NOT_FOUND);
        }
        TargetDates target = TargetDates.select(from, to, weekdays, hotelSettingService.get().currentBusinessDate());
        List<InventoryRow> rows = inventoryJdbcRepository.lockRows(roomTypeId, target.dates());
        checkAllRowsExist(rows, target.dates());

        List<InventoryRow> changed = rows.stream().filter(row -> !current.apply(row).equals(value)).toList();
        List<LocalDate> changedDates = changed.stream().map(InventoryRow::date).toList();
        if (!changed.isEmpty()) {
            writer.accept(changedDates, value);
            auditLogService.record(new AuditEntry(AuditActor.user(actorId), AuditAction.UPDATE, AUDIT_TARGET,
                    roomTypeId,
                    Map.of("days", auditDays(changed, field, current)),
                    Map.of("days", auditDays(changed, field, row -> value)),
                    null));
        }
        return new InventoryUpdateResponse(changed.size(), target.skippedPastDates());
    }

    private static void checkAllRowsExist(List<InventoryRow> rows, Collection<LocalDate> dates) {
        Set<LocalDate> found = rows.stream().map(InventoryRow::date).collect(Collectors.toSet());
        List<LocalDate> missing = dates.stream().filter(date -> !found.contains(date)).toList();
        if (!missing.isEmpty()) {
            throw TargetDates.outOfInventoryRange(missing);
        }
    }

    private static <T> List<Map<String, Object>> auditDays(List<InventoryRow> rows, String field,
            Function<InventoryRow, T> value) {
        return rows.stream()
                .map(row -> {
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("date", row.date().toString());
                    entry.put(field, value.apply(row));
                    return entry;
                })
                .toList();
    }
}
