package com.ssafy.hotelpms.operations.assignment.service;

import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.RevertUpgradeCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.TouchCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.UpgradeCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.domain.TypeChange;
import com.ssafy.hotelpms.operations.assignment.dto.AssignRoomCommand;
import com.ssafy.hotelpms.operations.assignment.dto.AssignRoomResponse;
import com.ssafy.hotelpms.operations.assignment.dto.AssignRoomResponse.AssignmentItem;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// OP-07. AI 배정 제안 승인도 이 메서드로 적용(계약 ⑨)
@Service
@RequiredArgsConstructor
public class RoomAssignmentService {

    private static final String AUDIT_TARGET = "ROOM_ASSIGNMENT";
    private static final String CONFIRMED = "CONFIRMED";
    private static final String ROOM_OVERLAP_CONSTRAINT = "room_assignment_no_overlap";
    private static final String RESERVATION_OVERLAP_CONSTRAINT = "room_assignment_one_per_reservation";

    private final AssignmentLookups lookups;
    private final RoomRepository roomRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final ReservationChangeContract reservationChangeContract;
    private final AiProposalRepository aiProposalRepository;
    private final HotelSettingService hotelSettingService;
    private final AuditLogService auditLogService;

    // 잠금 순서: 호실 → 예약 → 재고. 고장 등록(호실 → 재고)과 같은 방향
    @Transactional
    public AssignRoomResponse assign(AssignRoomCommand command) {
        ReservationView reservation = lookups.reservation(command.reservationId());
        if (!CONFIRMED.equals(reservation.status())) {
            throw new CustomException(SalesErrorCode.INVALID_STATUS);
        }
        Room room = roomRepository.findByIdForUpdate(command.roomId())
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        Map<Long, RoomTypeItem> roomTypes = lookups.roomTypes();
        LocalDate startDate = reservation.checkInDate();
        LocalDate endDate = reservation.checkOutDate();
        checkRoom(room, reservation, roomTypes, startDate, endDate);

        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        TypeChange typeChange = TypeChange.of(room.getRoomTypeId(), reservation.roomTypeId(),
                reservation.bookedRoomTypeId());
        ReservationSummary summary = changeType(typeChange, room, command, businessDate);

        List<RoomAssignment> released = roomAssignmentRepository.findValidByReservationId(command.reservationId());
        released.forEach(RoomAssignment::release);
        RoomAssignment created = saveAssignment(RoomAssignment.create(command.reservationId(), room.getId(),
                startDate, endDate, command.actorId(), command.aiProposalId()), released);
        aiProposalRepository.expireRoomAssign(command.reservationId());

        recordAudit(command, released, created, room);
        return new AssignRoomResponse(summary.reservationId(), summary.version(),
                codeOf(roomTypes, summary.roomTypeId()), codeOf(roomTypes, summary.bookedRoomTypeId()),
                summary.roomTypeId() != summary.bookedRoomTypeId(), typeChange,
                new AssignmentItem(created.getId(), room.getId(), room.getRoomNo(), created.getStartDate(),
                        created.getEndDate()),
                released.isEmpty() ? null : released.getFirst().getId());
    }

    private void checkRoom(Room room, ReservationView reservation, Map<Long, RoomTypeItem> roomTypes,
            LocalDate startDate, LocalDate endDate) {
        if (!room.isActive()) {
            throw new CustomException(OperationsErrorCode.ASSIGN_ROOM_INACTIVE);
        }
        RoomTypeItem roomType = roomTypes.get(room.getRoomTypeId());
        RoomTypeItem bookedType = roomTypes.get(reservation.bookedRoomTypeId());
        if (roomType.rank() < bookedType.rank()) {
            throw new CustomException(OperationsErrorCode.LOWER_ROOM_TYPE);
        }
        if (reservation.adults() + reservation.children() > roomType.maxOccupancy()) {
            throw new CustomException(OperationsErrorCode.OVER_MAX_OCCUPANCY);
        }
        // 배정은 끝 날짜 제외, 고장은 포함
        if (roomOutOfOrderRepository.findFirstOverlapping(room.getId(), startDate, endDate.minusDays(1))
                .isPresent()) {
            throw new CustomException(OperationsErrorCode.ROOM_OUT_OF_ORDER);
        }
        boolean isTaken = roomAssignmentRepository.findValidOverlapping(startDate, endDate).stream()
                .anyMatch(assignment -> assignment.getRoomId() == room.getId()
                        && assignment.getReservationId() != reservation.reservationId());
        if (isTaken) {
            throw new CustomException(OperationsErrorCode.ROOM_ALREADY_ASSIGNED);
        }
    }

    // 같은 타입도 예약 버전을 올림(FR-AI0-05). 재고 이동과 매진 거부(S003)는 판매 쪽
    private ReservationSummary changeType(TypeChange typeChange, Room room, AssignRoomCommand command,
            LocalDate businessDate) {
        return switch (typeChange) {
            case NONE -> reservationChangeContract.touchForAssignment(new TouchCommand(command.reservationId(),
                    businessDate, command.actorId(), command.expectedVersion()));
            case UPGRADE -> reservationChangeContract.upgrade(new UpgradeCommand(command.reservationId(),
                    room.getRoomTypeId(), businessDate, command.actorId(), command.expectedVersion()));
            case REVERT -> reservationChangeContract.revertUpgrade(new RevertUpgradeCommand(command.reservationId(),
                    businessDate, command.actorId(), command.expectedVersion()));
        };
    }

    // 예약별 배타 제약: 해제를 먼저 반영
    private RoomAssignment saveAssignment(RoomAssignment assignment, List<RoomAssignment> released) {
        try {
            if (!released.isEmpty()) {
                roomAssignmentRepository.flush();
            }
            RoomAssignment saved = roomAssignmentRepository.save(assignment);
            roomAssignmentRepository.flush();
            return saved;
        } catch (DataIntegrityViolationException e) {
            throw translate(e);
        }
    }

    private static RuntimeException translate(DataIntegrityViolationException e) {
        String message = String.valueOf(e.getMostSpecificCause().getMessage());
        if (message.contains(ROOM_OVERLAP_CONSTRAINT)) {
            return new CustomException(OperationsErrorCode.ROOM_ALREADY_ASSIGNED);
        }
        if (message.contains(RESERVATION_OVERLAP_CONSTRAINT)) {
            return new CustomException(CommonErrorCode.STALE_VERSION);
        }
        return e;
    }

    // 감사 로그: reservationId로 예약 변경 이력 검색(SA-21)
    private void recordAudit(AssignRoomCommand command, List<RoomAssignment> released, RoomAssignment created,
            Room room) {
        AuditActor actor = AuditActor.user(command.actorId());
        for (RoomAssignment assignment : released) {
            Map<String, Object> before = new LinkedHashMap<>();
            before.put("reservationId", assignment.getReservationId());
            before.put("roomId", assignment.getRoomId());
            before.put("startDate", assignment.getStartDate());
            before.put("endDate", assignment.getEndDate());
            before.put("releasedAt", null);
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("reservationId", assignment.getReservationId());
            after.put("releasedAt", assignment.getReleasedAt());
            auditLogService.record(new AuditEntry(actor, AuditAction.RELEASE, AUDIT_TARGET, assignment.getId(),
                    before, after, command.reason()));
        }
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("reservationId", created.getReservationId());
        after.put("roomId", room.getId());
        after.put("roomNo", room.getRoomNo());
        after.put("startDate", created.getStartDate());
        after.put("endDate", created.getEndDate());
        after.put("aiProposalId", created.getAiProposalId());
        auditLogService.record(new AuditEntry(actor, AuditAction.CREATE, AUDIT_TARGET, created.getId(), null,
                after, command.reason()));
    }

    private static String codeOf(Map<Long, RoomTypeItem> roomTypes, long roomTypeId) {
        RoomTypeItem type = roomTypes.get(roomTypeId);
        return type == null ? null : type.code();
    }
}
