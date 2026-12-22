package com.ssafy.hotelpms.operations.assignment.service;

import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReservationEventService implements ReservationEventContract {

    private static final String REASON_CANCELLED = "예약 취소";
    private static final String REASON_NO_SHOW = "노쇼";
    private static final String REASON_DATES_CHANGED = "예약 기간 변경";

    private final RoomRepository roomRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final AiProposalRepository aiProposalRepository;
    private final AppUserRepository appUserRepository;
    private final AuditLogService auditLogService;

    @Override
    @Transactional
    public void handle(ReservationEvent event) {
        switch (event.type()) {
            case CONFIRMED -> {
            }
            case CANCELLED -> releaseAll(event, REASON_CANCELLED);
            case NO_SHOW -> releaseAll(event, REASON_NO_SHOW);
            case DATES_CHANGED -> followDates(event);
        }
    }

    private void releaseAll(ReservationEvent event, String reason) {
        AuditActor actor = actorOf(event.actorId());
        for (RoomAssignment assignment : roomAssignmentRepository.findValidByReservationId(event.reservationId())) {
            assignment.release();
            auditLogService.record(AssignmentAudits.released(actor, assignment, reason));
        }
        aiProposalRepository.expireRoomAssign(event.reservationId());
    }

    private void followDates(ReservationEvent event) {
        List<RoomAssignment> current = roomAssignmentRepository.findValidByReservationId(event.reservationId());
        if (current.size() != 1) {
            releaseAll(event, REASON_DATES_CHANGED);
            return;
        }
        RoomAssignment assignment = current.getFirst();
        Room room = roomRepository.findById(assignment.getRoomId()).orElse(null);
        if (room == null || !canFollow(room, event)) {
            releaseAll(event, REASON_DATES_CHANGED);
            return;
        }
        if (assignment.getStartDate().equals(event.checkInDate())
                && assignment.getEndDate().equals(event.checkOutDate())) {
            return;
        }
        AuditActor actor = actorOf(event.actorId());
        assignment.release();
        roomAssignmentRepository.flush();
        RoomAssignment moved = roomAssignmentRepository.saveAndFlush(RoomAssignment.create(event.reservationId(),
                room.getId(), event.checkInDate(), event.checkOutDate(), event.actorId(), null));
        auditLogService.record(AssignmentAudits.released(actor, assignment, REASON_DATES_CHANGED));
        auditLogService.record(AssignmentAudits.created(actor, moved, room, REASON_DATES_CHANGED));
        aiProposalRepository.expireRoomAssign(event.reservationId());
    }

    private boolean canFollow(Room room, ReservationEvent event) {
        if (!room.isActive() || room.getRoomTypeId() != event.roomTypeId()) {
            return false;
        }
        boolean isOutOfOrder = roomOutOfOrderRepository.findFirstOverlapping(room.getId(), event.checkInDate(),
                event.checkOutDate().minusDays(1)).isPresent();
        if (isOutOfOrder) {
            return false;
        }
        return roomAssignmentRepository.findValidOverlapping(event.checkInDate(), event.checkOutDate()).stream()
                .noneMatch(other -> other.getRoomId() == room.getId()
                        && other.getReservationId() != event.reservationId());
    }

    private AuditActor actorOf(long actorId) {
        boolean isSystem = appUserRepository.findById(actorId)
                .map(AppUser::getRole)
                .filter(role -> role == Role.SYSTEM)
                .isPresent();
        return isSystem ? AuditActor.system(actorId) : AuditActor.user(actorId);
    }
}
