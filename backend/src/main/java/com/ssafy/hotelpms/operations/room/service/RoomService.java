package com.ssafy.hotelpms.operations.room.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCountCommand;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomFeature;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import com.ssafy.hotelpms.operations.room.dto.CreateRoomRequest;
import com.ssafy.hotelpms.operations.room.dto.RoomResponse;
import com.ssafy.hotelpms.operations.room.dto.UpdateRoomRequest;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RoomService {

    private static final String AUDIT_TARGET = "ROOM";

    private final RoomRepository roomRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final RoomCountContract roomCountContract;
    private final HotelSettingService hotelSettingService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public List<RoomResponse> findRooms() {
        LocalDate businessDate = businessDate();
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

    @Transactional
    public RoomResponse createRoom(long actorId, CreateRoomRequest request) {
        LocalDate businessDate = businessDate();
        String roomTypeCode = findRoomTypeCode(request.roomTypeId());
        String roomNo = request.roomNo().strip();
        if (roomRepository.existsByRoomNo(roomNo)) {
            throw invalidField("roomNo", "이미 있는 호실 번호입니다");
        }

        Room room = roomRepository.save(Room.create(roomNo, request.floor().shortValue(), request.roomTypeId(),
                normalizeFeatures(request.features()), blankToNull(request.memo()), request.active()));
        if (room.isActive()) {
            roomCountContract.changeRoomCount(new RoomCountCommand(room.getRoomTypeId(), 1, businessDate, actorId));
        }

        auditLogService.record(new AuditEntry(
                AuditActor.user(actorId), AuditAction.CREATE, AUDIT_TARGET, room.getId(), null, auditFields(room), null));
        return RoomResponse.of(room, roomTypeCode, null, false);
    }

    @Transactional
    public RoomResponse updateRoom(long actorId, long roomId, UpdateRoomRequest request) {
        LocalDate businessDate = businessDate();
        Room room = roomRepository.findByIdForUpdate(roomId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (room.getVersion() != request.version()) {
            throw new CustomException(CommonErrorCode.STALE_VERSION);
        }
        String roomTypeCode = findRoomTypeCode(request.roomTypeId());
        String roomNo = request.roomNo().strip();
        if (roomRepository.existsByRoomNoAndIdNot(roomNo, roomId)) {
            throw invalidField("roomNo", "이미 있는 호실 번호입니다");
        }
        List<String> features = normalizeFeatures(request.features());

        boolean hasFutureAssignment = roomRepository.existsFutureAssignment(roomId, businessDate);
        RoomOutOfOrder outOfOrder = roomOutOfOrderRepository.findFirstCurrentOrUpcoming(roomId, businessDate)
                .orElse(null);
        long oldTypeId = room.getRoomTypeId();
        boolean wasActive = room.isActive();
        checkTypeAndActiveChange(oldTypeId, wasActive, request.roomTypeId(), request.active(),
                hasFutureAssignment, outOfOrder != null);

        Map<String, Object> before = auditFields(room);
        room.update(roomNo, request.floor().shortValue(), request.roomTypeId(), features,
                blankToNull(request.memo()), request.active());
        changeRoomCounts(oldTypeId, wasActive, room.getRoomTypeId(), room.isActive(), businessDate, actorId);
        roomRepository.flush();

        Map<String, Object> after = auditFields(room);
        before.keySet().removeIf(key -> Objects.equals(before.get(key), after.get(key)));
        after.keySet().retainAll(before.keySet());
        if (!before.isEmpty()) {
            auditLogService.record(new AuditEntry(
                    AuditActor.user(actorId), AuditAction.UPDATE, AUDIT_TARGET, roomId, before, after, null));
        }
        return RoomResponse.of(room, roomTypeCode, outOfOrder, hasFutureAssignment);
    }

    // 끄면서 타입도 바꾸면 결과가 사용 안 함 호실이라 O059 하나로 막는다
    private void checkTypeAndActiveChange(long oldTypeId, boolean wasActive, long newTypeId, boolean nowActive,
            boolean hasFutureAssignment, boolean hasFutureOutOfOrder) {
        if (wasActive && !nowActive) {
            if (hasFutureAssignment || hasFutureOutOfOrder) {
                throw new CustomException(OperationsErrorCode.ROOM_DEACTIVATE_BLOCKED);
            }
            return;
        }
        if (oldTypeId == newTypeId) {
            return;
        }
        if (wasActive && hasFutureAssignment) {
            throw new CustomException(OperationsErrorCode.ROOM_TYPE_LOCKED_BY_ASSIGNMENT);
        }
        if (hasFutureOutOfOrder) {
            throw new CustomException(OperationsErrorCode.ROOM_TYPE_LOCKED_BY_OOO);
        }
    }

    // 재고 잠금 순서((타입, 날짜) 순)를 지키려고 타입 id 순으로 부른다
    private void changeRoomCounts(long oldTypeId, boolean wasActive, long newTypeId, boolean nowActive,
            LocalDate businessDate, long actorId) {
        Map<Long, Integer> deltas = new TreeMap<>();
        if (wasActive) {
            deltas.merge(oldTypeId, -1, Integer::sum);
        }
        if (nowActive) {
            deltas.merge(newTypeId, 1, Integer::sum);
        }
        deltas.forEach((roomTypeId, delta) -> {
            if (delta != 0) {
                roomCountContract.changeRoomCount(new RoomCountCommand(roomTypeId, delta, businessDate, actorId));
            }
        });
    }

    private String findRoomTypeCode(long roomTypeId) {
        return roomTypeQueryContract.findRoomTypes().stream()
                .filter(type -> type.id() == roomTypeId)
                .map(RoomTypeItem::code)
                .findFirst()
                .orElseThrow(() -> invalidField("roomTypeId", "객실 타입을 고르십시오"));
    }

    private List<String> normalizeFeatures(List<String> features) {
        if (features == null) {
            return List.of();
        }
        List<String> distinct = features.stream().distinct().toList();
        if (!distinct.stream().allMatch(RoomFeature::isKnown)) {
            throw invalidField("features", "없는 객실 태그입니다");
        }
        if (RoomFeature.hasConflict(distinct)) {
            throw invalidField("features", "함께 고를 수 없는 특징입니다");
        }
        return distinct;
    }

    private Map<String, Object> auditFields(Room room) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("roomNo", room.getRoomNo());
        fields.put("floor", room.getFloor());
        fields.put("roomTypeId", room.getRoomTypeId());
        fields.put("features", List.copyOf(room.getFeatures()));
        fields.put("memo", room.getMemo());
        fields.put("active", room.isActive());
        return fields;
    }

    private LocalDate businessDate() {
        return hotelSettingService.get().currentBusinessDate();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static CustomException invalidField(String field, String message) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return new CustomException(errorCode, errorCode.getMessage(), List.of(new FieldErrorResponse(field, message)));
    }
}
