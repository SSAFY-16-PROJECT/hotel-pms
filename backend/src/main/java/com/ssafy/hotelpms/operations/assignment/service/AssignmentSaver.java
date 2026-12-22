package com.ssafy.hotelpms.operations.assignment.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class AssignmentSaver {

    private static final String ROOM_OVERLAP_CONSTRAINT = "room_assignment_no_overlap";
    private static final String RESERVATION_OVERLAP_CONSTRAINT = "room_assignment_one_per_reservation";

    private final RoomAssignmentRepository roomAssignmentRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;

    void checkRoom(Room room, RoomTypeItem roomType, RoomTypeItem lowestType, ReservationView reservation,
            LocalDate startDate, LocalDate endDate) {
        if (!room.isActive()) {
            throw new CustomException(OperationsErrorCode.ASSIGN_ROOM_INACTIVE);
        }
        if (roomType.rank() < lowestType.rank()) {
            throw new CustomException(OperationsErrorCode.LOWER_ROOM_TYPE);
        }
        if (reservation.adults() + reservation.children() > roomType.maxOccupancy()) {
            throw new CustomException(OperationsErrorCode.OVER_MAX_OCCUPANCY);
        }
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

    RoomAssignment save(RoomAssignment assignment) {
        try {
            roomAssignmentRepository.flush();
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
}
