package com.ssafy.hotelpms.operations.assignment.service;

import com.ssafy.hotelpms.ai.proposal.domain.ProposalKind;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.TouchCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.UpgradeCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import com.ssafy.hotelpms.operations.assignment.domain.AssignmentCoverage;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.domain.RoomChangeReason;
import com.ssafy.hotelpms.operations.assignment.domain.TypeChange;
import com.ssafy.hotelpms.operations.assignment.dto.AssignRoomResponse.AssignmentItem;
import com.ssafy.hotelpms.operations.assignment.dto.ChangeRoomCommand;
import com.ssafy.hotelpms.operations.assignment.dto.ChangeRoomRequest;
import com.ssafy.hotelpms.operations.assignment.dto.ChangeRoomResponse;
import com.ssafy.hotelpms.operations.assignment.dto.ChangeRoomResponse.OldAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.housekeeping.service.HousekeepingTaskService;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RoomChangeService {

    private static final String IN_HOUSE = "IN_HOUSE";

    private final AssignmentLookups lookups;
    private final AssignmentSaver assignmentSaver;
    private final RoomRepository roomRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final ReservationChangeContract reservationChangeContract;
    private final HousekeepingTaskService housekeepingTaskService;
    private final AiProposalRepository aiProposalRepository;
    private final HotelSettingService hotelSettingService;
    private final AuditLogService auditLogService;

    @Transactional
    public ChangeRoomResponse change(long actorId, long reservationId, ChangeRoomRequest request) {
        RoomChangeReason reason = RoomChangeReason.valueOf(request.reasonCode());
        if (reason == RoomChangeReason.OTHER && (request.reasonText() == null || request.reasonText().isBlank())) {
            throw invalidField("reasonText", "사유를 입력하십시오");
        }
        return change(new ChangeRoomCommand(reservationId, request.roomId(), request.version(), actorId, null,
                reason.withText(request.reasonText())));
    }

    @Transactional
    public ChangeRoomResponse change(ChangeRoomCommand command) {
        ReservationView reservation = lookups.reservation(command.reservationId());
        if (!IN_HOUSE.equals(reservation.status())) {
            throw new CustomException(SalesErrorCode.INVALID_STATUS);
        }
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        if (!reservation.checkOutDate().isAfter(businessDate)) {
            throw new CustomException(OperationsErrorCode.NO_NIGHTS_TO_SHORTEN);
        }
        Room newRoom = roomRepository.findByIdForUpdate(command.roomId())
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        RoomAssignment current = currentAssignment(command.reservationId(), businessDate);
        if (current.getRoomId() == newRoom.getId()) {
            throw invalidField("roomId", "지금 호실과 다른 호실을 고르십시오");
        }
        Map<Long, RoomTypeItem> roomTypes = lookups.roomTypes();
        assignmentSaver.checkRoom(newRoom, roomTypes.get(newRoom.getRoomTypeId()),
                roomTypes.get(reservation.roomTypeId()), reservation, businessDate, reservation.checkOutDate());
        checkReady(newRoom, command.reservationId(), businessDate);

        TypeChange typeChange = newRoom.getRoomTypeId() == reservation.roomTypeId()
                ? TypeChange.NONE : TypeChange.UPGRADE;
        ReservationSummary summary = changeType(typeChange, newRoom, command, businessDate);
        Room oldRoom = roomRepository.findByIdForUpdate(current.getRoomId()).orElseThrow();

        LocalDate oldEndDate = current.getEndDate();
        boolean isUsed = current.getStartDate().isBefore(businessDate);
        if (isUsed) {
            current.endOn(businessDate);
        } else {
            current.release();
        }
        RoomAssignment created = assignmentSaver.save(RoomAssignment.create(command.reservationId(), newRoom.getId(),
                businessDate, reservation.checkOutDate(), command.actorId(), command.aiProposalId()));
        oldRoom.markDirty();
        housekeepingTaskService.createCheckoutTask(oldRoom.getId(), businessDate);
        aiProposalRepository.expireOpen(ProposalKind.ROOM_MOVE.name(), "RESERVATION", command.reservationId());

        AuditActor actor = AuditActor.user(command.actorId());
        auditLogService.record(isUsed
                ? AssignmentAudits.shortened(actor, current, oldRoom, oldEndDate, command.reason())
                : AssignmentAudits.released(actor, current, command.reason()));
        auditLogService.record(AssignmentAudits.created(actor, created, newRoom, command.reason()));

        return new ChangeRoomResponse(summary.reservationId(), summary.version(),
                roomTypes.get(summary.roomTypeId()).code(), summary.roomTypeId() != summary.bookedRoomTypeId(),
                typeChange,
                new OldAssignment(current.getId(), oldRoom.getRoomNo(), current.getEndDate(),
                        current.getReleasedAt()),
                new AssignmentItem(created.getId(), newRoom.getId(), newRoom.getRoomNo(), created.getStartDate(),
                        created.getEndDate()));
    }

    private RoomAssignment currentAssignment(long reservationId, LocalDate businessDate) {
        return AssignmentCoverage.of(roomAssignmentRepository.findValidByReservationId(reservationId))
                .on(businessDate)
                .orElseThrow(() -> new IllegalStateException(
                        "투숙 중인 호실이 없습니다: reservationId=" + reservationId));
    }

    private void checkReady(Room room, long reservationId, LocalDate businessDate) {
        if (!room.getHkStatus().isReady()
                || roomAssignmentRepository.isPreviousGuestStaying(room.getId(), reservationId, businessDate)) {
            throw new CustomException(OperationsErrorCode.MOVE_ROOM_NOT_READY,
                    "%s호 청소가 끝나지 않아 옮길 수 없습니다. 다른 호실을 고르십시오.".formatted(room.getRoomNo()));
        }
    }

    private ReservationSummary changeType(TypeChange typeChange, Room room, ChangeRoomCommand command,
            LocalDate businessDate) {
        if (typeChange == TypeChange.NONE) {
            return reservationChangeContract.touchForAssignment(new TouchCommand(command.reservationId(),
                    businessDate, command.actorId(), command.expectedVersion()));
        }
        return reservationChangeContract.upgrade(new UpgradeCommand(command.reservationId(), room.getRoomTypeId(),
                businessDate, command.actorId(), command.expectedVersion()));
    }

    private static CustomException invalidField(String field, String message) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return new CustomException(errorCode, errorCode.getMessage(),
                List.of(new FieldErrorResponse(field, message)));
    }
}
