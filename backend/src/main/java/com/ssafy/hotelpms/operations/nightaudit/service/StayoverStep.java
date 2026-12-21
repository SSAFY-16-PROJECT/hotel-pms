package com.ssafy.hotelpms.operations.nightaudit.service;

import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingReservations;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class StayoverStep {

    private final RoomAssignmentRepository roomAssignmentRepository;
    private final RoomRepository roomRepository;
    private final HousekeepingTaskRepository housekeepingTaskRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(ClosingReservations closing) {
        if (closing.staying().isEmpty()) {
            return;
        }
        LocalDate businessDate = closing.businessDate();
        Map<Long, Long> sleptRoomIds = roomAssignmentRepository
                .findValidByReservationIds(idsOf(closing.staying())).stream()
                .filter(assignment -> assignment.covers(businessDate))
                .collect(Collectors.toMap(RoomAssignment::getReservationId, RoomAssignment::getRoomId));

        roomRepository.findAllByIdForUpdate(sleptRoomIds.values()).forEach(Room::markDirty);
        for (long reservationId : idsOf(closing.stayingOver())) {
            Long roomId = sleptRoomIds.get(reservationId);
            if (roomId != null) {
                housekeepingTaskRepository.insertStayoverIfAbsent(roomId, businessDate.plusDays(1));
            }
        }
    }

    private static List<Long> idsOf(List<ReservationView> reservations) {
        return reservations.stream().map(ReservationView::reservationId).toList();
    }
}
