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

// 계약 ④: 판매 영역이 예약 확정·도착 전 기간 변경·취소·노쇼 트랜잭션 안에서 부름(D-31)
// 예약 버전은 판매 쪽이 같은 트랜잭션에서 올리므로 여기서 계약 ②를 다시 부르지 않음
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
            // 프론트 목록은 조회할 때 계산하므로 할 일 없음(FR-B3-04)
            case CONFIRMED -> {
            }
            case CANCELLED -> releaseAll(event, REASON_CANCELLED);
            case NO_SHOW -> releaseAll(event, REASON_NO_SHOW);
            case DATES_CHANGED -> followDates(event);
        }
    }

    // 도착 전이라 한 번도 쓰지 않은 배정: released_at으로 무효(UC-16 3c)
    private void releaseAll(ReservationEvent event, String reason) {
        AuditActor actor = actorOf(event.actorId());
        for (RoomAssignment assignment : roomAssignmentRepository.findValidByReservationId(event.reservationId())) {
            assignment.release();
            auditLogService.record(AssignmentAudits.released(actor, assignment, reason));
        }
        // 대상 예약이 바뀌었으니 승인 대기 중인 배정 제안도 만료(FR-AI0-05)
        aiProposalRepository.expireRoomAssign(event.reservationId());
    }

    // 같은 호실이 새 기간에 비어 있으면 따라가고, 아니면 해제해 미배정으로 도착 목록에 보임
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
        // 시작일은 고치지 않는 값이라 해제 후 같은 호실로 새로 만듦. 예약별 배타 제약 때문에 해제를 먼저 반영
        AuditActor actor = actorOf(event.actorId());
        assignment.release();
        roomAssignmentRepository.flush();
        RoomAssignment moved = roomAssignmentRepository.saveAndFlush(RoomAssignment.create(event.reservationId(),
                room.getId(), event.checkInDate(), event.checkOutDate(), event.actorId(), null));
        auditLogService.record(AssignmentAudits.released(actor, assignment, REASON_DATES_CHANGED));
        auditLogService.record(AssignmentAudits.created(actor, moved, room, REASON_DATES_CHANGED));
        aiProposalRepository.expireRoomAssign(event.reservationId());
    }

    // 사용 중, 같은 타입(타입이 바뀌면 해제), 새 기간에 고장 없음([시작, 끝]), 다른 예약 배정 없음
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

    // OTA 수신·자동 처리는 SYSTEM 계정으로 옴
    private AuditActor actorOf(long actorId) {
        boolean isSystem = appUserRepository.findById(actorId)
                .map(AppUser::getRole)
                .filter(role -> role == Role.SYSTEM)
                .isPresent();
        return isSystem ? AuditActor.system(actorId) : AuditActor.user(actorId);
    }
}
