package com.ssafy.hotelpms.operations.room.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.OutOfOrderCommand;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCount;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import com.ssafy.hotelpms.operations.room.dto.AssignedReservation;
import com.ssafy.hotelpms.operations.room.dto.CreateOutOfOrderRequest;
import com.ssafy.hotelpms.operations.room.dto.OutOfOrderImpactResponse;
import com.ssafy.hotelpms.operations.room.dto.OutOfOrderImpactResponse.ImpactDay;
import com.ssafy.hotelpms.operations.room.dto.OutOfOrderReleaseResponse;
import com.ssafy.hotelpms.operations.room.dto.OutOfOrderResponse;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RoomOutOfOrderService {

    private static final String AUDIT_TARGET = "ROOM_OUT_OF_ORDER";

    private final RoomRepository roomRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final RoomCountContract roomCountContract;
    private final ReservationQueryContract reservationQueryContract;
    private final HotelSettingService hotelSettingService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public OutOfOrderImpactResponse findImpact(long roomId, LocalDate startDate, LocalDate endDate) {
        Room room = roomRepository.findById(roomId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        checkRegistrable(room, startDate, endDate);

        List<ImpactDay> days = roomCountContract.findCounts(room.getRoomTypeId(), startDate, endDate).stream()
                .map(OutOfOrderImpactResponse::impactOf)
                .toList();
        List<LocalDate> overbookingDates = days.stream()
                .filter(day -> day.overAfter() > 0)
                .map(ImpactDay::stayDate)
                .toList();
        List<AssignedReservation> assignedReservations = findAssignedReservations(room.getId(), startDate, endDate);
        RoomTypeItem roomType = findRoomType(room.getRoomTypeId());

        return new OutOfOrderImpactResponse(room.getId(), room.getRoomNo(), room.getFloor(), room.getRoomTypeId(),
                roomType == null ? null : roomType.code(), roomType == null ? null : roomType.nameKo(),
                startDate, endDate, days, overbookingDates, assignedReservations, assignedReservations.isEmpty());
    }

    @Transactional
    public OutOfOrderResponse register(long actorId, long roomId, CreateOutOfOrderRequest request) {
        return register(actorId, roomId, request, null);
    }

    @Transactional
    public OutOfOrderResponse register(long actorId, long roomId, CreateOutOfOrderRequest request,
            String auditReason) {
        // 배정 저장도 같은 호실 행을 잠근다
        Room room = roomRepository.findByIdForUpdate(roomId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        checkRegistrable(room, request.startDate(), request.endDate());

        List<AssignedReservation> assignedReservations =
                findAssignedReservations(roomId, request.startDate(), request.endDate());
        if (!assignedReservations.isEmpty()) {
            throw new CustomException(OperationsErrorCode.OOO_HAS_ASSIGNMENT,
                    "배정된 예약 %d건을 먼저 다른 호실로 옮기십시오".formatted(assignedReservations.size()),
                    Map.of("reservations", assignedReservations));
        }

        RoomOutOfOrder outOfOrder = roomOutOfOrderRepository.save(RoomOutOfOrder.create(
                roomId, request.startDate(), request.endDate(), request.reason().strip(), actorId));
        roomCountContract.reduceForOutOfOrder(new OutOfOrderCommand(
                room.getRoomTypeId(), outOfOrder.getStartDate(), outOfOrder.getEndDate(), actorId));
        List<LocalDate> overbookingDates = roomCountContract
                .findCounts(room.getRoomTypeId(), outOfOrder.getStartDate(), outOfOrder.getEndDate()).stream()
                .filter(count -> count.soldCount() > count.roomCount() - count.outOfOrderCount())
                .map(RoomCount::stayDate)
                .toList();

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("roomId", roomId);
        after.put("startDate", outOfOrder.getStartDate());
        after.put("endDate", outOfOrder.getEndDate());
        after.put("reason", outOfOrder.getReason());
        auditLogService.record(new AuditEntry(AuditActor.user(actorId), AuditAction.CREATE, AUDIT_TARGET,
                outOfOrder.getId(), null, after, auditReason));
        return OutOfOrderResponse.of(outOfOrder, room, overbookingDates);
    }

    @Transactional
    public OutOfOrderReleaseResponse release(long actorId, long roomId, long outOfOrderId) {
        LocalDate businessDate = businessDate();
        Room room = roomRepository.findByIdForUpdate(roomId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        RoomOutOfOrder outOfOrder = roomOutOfOrderRepository.findByIdForUpdate(outOfOrderId)
                .filter(found -> found.getRoomId() == roomId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (outOfOrder.isEndedOrReleased(businessDate)) {
            throw new CustomException(OperationsErrorCode.OOO_ALREADY_ENDED);
        }

        Map<String, Object> before = releaseAuditFields(outOfOrder);
        LocalDate restoredTo = outOfOrder.getEndDate();
        LocalDate restoredFrom;
        HkStatus hkStatusBefore = room.getHkStatus();
        if (outOfOrder.hasStarted(businessDate)) {
            restoredFrom = businessDate;
            outOfOrder.endEarly(businessDate);
            room.markDirty();
        } else {
            restoredFrom = outOfOrder.getStartDate();
            outOfOrder.release();
        }
        roomCountContract.restoreForOutOfOrder(
                new OutOfOrderCommand(room.getRoomTypeId(), restoredFrom, restoredTo, actorId));

        Map<String, Object> after = releaseAuditFields(outOfOrder);
        if (room.getHkStatus() != hkStatusBefore) {
            after.put("hkStatus", room.getHkStatus());
        }
        auditLogService.record(new AuditEntry(AuditActor.user(actorId), AuditAction.RELEASE, AUDIT_TARGET,
                outOfOrderId, before, after, null));
        return OutOfOrderReleaseResponse.of(outOfOrder, room, restoredFrom, restoredTo);
    }

    private void checkRegistrable(Room room, LocalDate startDate, LocalDate endDate) {
        if (startDate == null) {
            throw RoomInputErrors.invalidField("startDate", "시작일을 입력하십시오");
        }
        if (endDate == null) {
            throw RoomInputErrors.invalidField("endDate", "마지막 날을 입력하십시오");
        }
        if (startDate.isBefore(businessDate())) {
            throw RoomInputErrors.invalidField("startDate", "시작일은 영업일 이후여야 합니다");
        }
        if (endDate.isBefore(startDate)) {
            throw RoomInputErrors.invalidField("endDate", "마지막 날은 시작일 이후여야 합니다");
        }
        if (!room.isActive()) {
            throw new CustomException(OperationsErrorCode.ROOM_INACTIVE);
        }
        roomOutOfOrderRepository.findFirstOverlapping(room.getId(), startDate, endDate)
                .ifPresent(overlap -> {
                    Map<String, Object> detail = new LinkedHashMap<>();
                    detail.put("id", overlap.getId());
                    detail.put("startDate", overlap.getStartDate());
                    detail.put("endDate", overlap.getEndDate());
                    throw new CustomException(OperationsErrorCode.OOO_OVERLAP,
                            OperationsErrorCode.OOO_OVERLAP.getMessage(), detail);
                });
    }

    private List<AssignedReservation> findAssignedReservations(long roomId, LocalDate startDate, LocalDate endDate) {
        List<RoomAssignment> assignments =
                roomAssignmentRepository.findOverlappingOutOfOrder(roomId, startDate, endDate);
        if (assignments.isEmpty()) {
            return List.of();
        }
        Map<Long, ReservationView> reservations = reservationQueryContract
                .findReservations(assignments.stream().map(RoomAssignment::getReservationId).toList()).stream()
                .collect(Collectors.toMap(ReservationView::reservationId, Function.identity()));
        return assignments.stream()
                .map(assignment -> AssignedReservation.of(assignment, reservations.get(assignment.getReservationId())))
                .toList();
    }

    private RoomTypeItem findRoomType(long roomTypeId) {
        return roomTypeQueryContract.findRoomTypes().stream()
                .filter(type -> type.id() == roomTypeId)
                .findFirst()
                .orElse(null);
    }

    private Map<String, Object> releaseAuditFields(RoomOutOfOrder outOfOrder) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("endDate", outOfOrder.getEndDate());
        fields.put("releasedAt", outOfOrder.getReleasedAt());
        return fields;
    }

    private LocalDate businessDate() {
        return hotelSettingService.get().currentBusinessDate();
    }
}
