package com.ssafy.hotelpms.operations.nightaudit.service;

import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingReservations;
import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class HousekeepingStep {

    private final RoomAssignmentRepository roomAssignmentRepository;
    private final RoomRepository roomRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final HousekeepingTaskRepository housekeepingTaskRepository;

    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(ClosingReservations closing) {
        LocalDate businessDate = closing.businessDate();
        LocalDate nextDate = businessDate.plusDays(1);
        Map<Long, Long> sleptRoomIds = sleptRoomIds(closing);
        List<Room> rooms = lockRooms(sleptRoomIds, businessDate);
        rejectInProgress(businessDate);

        createCheckouts(rooms, Set.copyOf(sleptRoomIds.values()), nextDate);
        rooms.stream().filter(room -> sleptRoomIds.containsValue(room.getId())).forEach(Room::markDirty);
        createStayovers(closing, sleptRoomIds, nextDate);
    }

    private Map<Long, Long> sleptRoomIds(ClosingReservations closing) {
        if (closing.staying().isEmpty()) {
            return Map.of();
        }
        return roomAssignmentRepository.findValidByReservationIds(idsOf(closing.staying())).stream()
                .filter(assignment -> assignment.covers(closing.businessDate()))
                .collect(Collectors.toMap(RoomAssignment::getReservationId, RoomAssignment::getRoomId));
    }

    private List<Room> lockRooms(Map<Long, Long> sleptRoomIds, LocalDate businessDate) {
        Set<Long> roomIds = new HashSet<>(sleptRoomIds.values());
        housekeepingTaskRepository.findOpenByBusinessDate(businessDate)
                .forEach(task -> roomIds.add(task.getRoomId()));
        roomIds.addAll(roomRepository.findActiveIdsByHkStatus(HkStatus.DIRTY));
        roomIds.addAll(roomRepository.findActiveIdsByHkStatus(HkStatus.CLEANING));
        return roomIds.isEmpty() ? List.of() : roomRepository.findAllByIdForUpdate(roomIds);
    }

    private void rejectInProgress(LocalDate businessDate) {
        if (!housekeepingTaskRepository
                .findByBusinessDateAndStatusOrderById(businessDate, HousekeepingTaskStatus.IN_PROGRESS).isEmpty()) {
            throw new CustomException(OperationsErrorCode.NA_PRECHECK_CHANGED);
        }
    }

    private void createCheckouts(List<Room> rooms, Set<Long> sleptRoomIds, LocalDate nextDate) {
        Set<Long> outOfOrderRoomIds = roomOutOfOrderRepository.findOverlapping(nextDate, nextDate).stream()
                .map(RoomOutOfOrder::getRoomId)
                .collect(Collectors.toSet());
        rooms.stream()
                .filter(room -> room.getHkStatus() == HkStatus.DIRTY || room.getHkStatus() == HkStatus.CLEANING)
                .map(Room::getId)
                .filter(roomId -> !sleptRoomIds.contains(roomId) && !outOfOrderRoomIds.contains(roomId))
                .forEach(roomId -> housekeepingTaskRepository.insertCheckoutIfAbsent(roomId, nextDate));
    }

    private void createStayovers(ClosingReservations closing, Map<Long, Long> sleptRoomIds, LocalDate nextDate) {
        for (long reservationId : idsOf(closing.stayingOver())) {
            Long roomId = sleptRoomIds.get(reservationId);
            if (roomId != null) {
                housekeepingTaskRepository.insertStayoverIfAbsent(roomId, nextDate);
            }
        }
    }

    private static List<Long> idsOf(List<ReservationView> reservations) {
        return reservations.stream().map(ReservationView::reservationId).toList();
    }
}
