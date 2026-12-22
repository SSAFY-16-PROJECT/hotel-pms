package com.ssafy.hotelpms.sales.roomtype.service;

import com.ssafy.hotelpms.channel.outbound.repository.OutboxJdbcRepository;
import com.ssafy.hotelpms.channel.overbooking.repository.OverbookingCaseJdbcRepository;
import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.rate.domain.RatePlan;
import com.ssafy.hotelpms.sales.rate.repository.DailyRateJdbcRepository;
import com.ssafy.hotelpms.sales.rate.repository.RatePlanRepository;
import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import com.ssafy.hotelpms.sales.roomtype.dto.CreateRoomTypeRequest;
import com.ssafy.hotelpms.sales.roomtype.dto.RoomTypeResponse;
import com.ssafy.hotelpms.sales.roomtype.dto.UpdateRoomTypeRequest;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RoomTypeService {

    public static final int OPEN_DAYS = 365;
    private static final String AUDIT_TARGET = "ROOM_TYPE";
    private static final String CODE_CONSTRAINT = "room_type_code_key";
    private static final String RANK_CONSTRAINT = "room_type_rank_key";

    private final RoomTypeRepository roomTypeRepository;
    private final RatePlanRepository ratePlanRepository;
    private final InventoryJdbcRepository inventoryJdbcRepository;
    private final DailyRateJdbcRepository dailyRateJdbcRepository;
    private final OutboxJdbcRepository outboxJdbcRepository;
    private final OverbookingCaseJdbcRepository overbookingCaseJdbcRepository;
    private final HotelSettingService hotelSettingService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public List<RoomTypeResponse> findRoomTypes() {
        Map<Long, Integer> roomCounts = inventoryJdbcRepository.findRoomCounts(businessDate());
        return roomTypeRepository.findAllByOrderByRankAsc().stream()
                .map(type -> RoomTypeResponse.of(type, roomCounts.getOrDefault(type.getId(), 0)))
                .toList();
    }

    @Transactional
    public RoomTypeResponse createRoomType(long actorId, CreateRoomTypeRequest request) {
        LocalDate businessDate = businessDate();
        RoomTypeInputs.checkOccupancy(request.baseOccupancy(), request.maxOccupancy());
        List<Long> ratePlanIds = ratePlanRepository.findAllByOrderByIdAsc().stream()
                .map(RatePlan::getId)
                .toList();
        Map<Long, Long> baseRates = RoomTypeInputs.baseRateAmounts(request.baseRates(), ratePlanIds);
        short rank = request.rank().shortValue();
        if (roomTypeRepository.existsByCode(request.code())) {
            throw new CustomException(SalesErrorCode.CODE_DUPLICATE);
        }
        if (roomTypeRepository.existsByRank(rank)) {
            throw new CustomException(SalesErrorCode.RANK_DUPLICATE);
        }

        RoomType type = saveNew(RoomType.create(
                request.code(),
                rank,
                request.nameKo().strip(),
                request.nameEn().strip(),
                request.baseOccupancy().shortValue(),
                request.maxOccupancy().shortValue(),
                RoomTypeInputs.blankToNull(request.description()),
                RoomTypeInputs.overbookRate(request.overbookRate()),
                request.onSale()));

        LocalDate lastDate = businessDate.plusDays(OPEN_DAYS - 1);
        inventoryJdbcRepository.createEmptyRows(type.getId(), businessDate, lastDate);
        baseRates.forEach((ratePlanId, amount) ->
                dailyRateJdbcRepository.createRates(type.getId(), ratePlanId, businessDate, lastDate, amount));

        Map<String, Object> after = auditFields(type);
        after.put("baseRates", baseRates);
        auditLogService.record(new AuditEntry(
                AuditActor.user(actorId), AuditAction.CREATE, AUDIT_TARGET, type.getId(), null, after, null));
        return RoomTypeResponse.of(type, 0);
    }

    @Transactional
    public RoomTypeResponse updateRoomType(long actorId, long roomTypeId, UpdateRoomTypeRequest request) {
        LocalDate businessDate = businessDate();
        RoomType type = roomTypeRepository.findByIdForUpdate(roomTypeId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (type.getVersion() != request.version()) {
            throw new CustomException(CommonErrorCode.STALE_VERSION);
        }
        RoomTypeInputs.checkOccupancy(request.baseOccupancy(), request.maxOccupancy());
        short rank = request.rank().shortValue();
        if (roomTypeRepository.existsByRankAndIdNot(rank, roomTypeId)) {
            throw new CustomException(SalesErrorCode.RANK_DUPLICATE);
        }

        Map<String, Object> before = auditFields(type);
        type.update(
                request.nameKo().strip(),
                request.nameEn().strip(),
                rank,
                request.baseOccupancy().shortValue(),
                request.maxOccupancy().shortValue(),
                RoomTypeInputs.blankToNull(request.description()),
                RoomTypeInputs.overbookRate(request.overbookRate()),
                request.onSale());
        try {
            roomTypeRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw duplicateError(e);
        }

        Map<String, Object> after = auditFields(type);
        before.keySet().removeIf(key -> Objects.equals(before.get(key), after.get(key)));
        after.keySet().retainAll(before.keySet());
        if (before.containsKey("onSale") || before.containsKey("overbookRate")) {
            outboxJdbcRepository.markAriFrom(roomTypeId, businessDate);
        }
        if (before.containsKey("overbookRate")) {
            overbookingCaseJdbcRepository.recheckFrom(roomTypeId, businessDate);
        }
        if (!before.isEmpty()) {
            auditLogService.record(new AuditEntry(
                    AuditActor.user(actorId), AuditAction.UPDATE, AUDIT_TARGET, roomTypeId, before, after, null));
        }
        return RoomTypeResponse.of(type, inventoryJdbcRepository.findRoomCount(roomTypeId, businessDate));
    }

    private RoomType saveNew(RoomType type) {
        try {
            return roomTypeRepository.saveAndFlush(type);
        } catch (DataIntegrityViolationException e) {
            throw duplicateError(e);
        }
    }

    private RuntimeException duplicateError(DataIntegrityViolationException e) {
        String constraint = e.getCause() instanceof ConstraintViolationException violation
                ? violation.getConstraintName()
                : null;
        if (CODE_CONSTRAINT.equals(constraint)) {
            return new CustomException(SalesErrorCode.CODE_DUPLICATE);
        }
        if (RANK_CONSTRAINT.equals(constraint)) {
            return new CustomException(SalesErrorCode.RANK_DUPLICATE);
        }
        return e;
    }

    private Map<String, Object> auditFields(RoomType type) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("code", type.getCode());
        fields.put("rank", type.getRank());
        fields.put("nameKo", type.getNameKo());
        fields.put("nameEn", type.getNameEn());
        fields.put("baseOccupancy", type.getBaseOccupancy());
        fields.put("maxOccupancy", type.getMaxOccupancy());
        fields.put("description", type.getDescription());
        fields.put("overbookRate", type.getOverbookRate());
        fields.put("onSale", type.isOnSale());
        return fields;
    }

    private LocalDate businessDate() {
        return hotelSettingService.get().currentBusinessDate();
    }
}
