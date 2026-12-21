package com.ssafy.hotelpms.operations.assignment.service;

import com.ssafy.hotelpms.contract.assignment.AssignmentQueryContract;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import com.ssafy.hotelpms.operations.assignment.repository.RoomAssignmentRepository;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AssignmentQueryService implements AssignmentQueryContract {

    private final NamedParameterJdbcTemplate namedJdbcTemplate;
    private final RoomRepository roomRepository;
    private final RoomAssignmentRepository roomAssignmentRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;

    @Override
    @Transactional(readOnly = true)
    public Map<Long, CurrentAssignment> findCurrentAssignments(Collection<Long> reservationIds) {
        Map<Long, CurrentAssignment> result = new LinkedHashMap<>();
        if (reservationIds.isEmpty()) {
            return result;
        }
        namedJdbcTemplate.query("""
                SELECT DISTINCT ON (ra.reservation_id) ra.reservation_id, ra.room_id, r.room_no, r.hk_status,
                       ra.start_date, ra.end_date
                FROM room_assignment ra
                JOIN room r ON r.id = ra.room_id
                WHERE ra.reservation_id IN (:ids) AND ra.released_at IS NULL
                ORDER BY ra.reservation_id, ra.start_date DESC
                """, new MapSqlParameterSource("ids", reservationIds), rs -> {
            long reservationId = rs.getLong("reservation_id");
            result.put(reservationId, new CurrentAssignment(reservationId, rs.getLong("room_id"),
                    rs.getString("room_no"), rs.getString("hk_status"), rs.getDate("start_date").toLocalDate(),
                    rs.getDate("end_date").toLocalDate()));
        });
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AssignmentPreview> previewDatesChange(long reservationId, long roomTypeId, LocalDate checkInDate,
            LocalDate checkOutDate) {
        List<RoomAssignment> current = roomAssignmentRepository.findValidByReservationId(reservationId);
        if (current.isEmpty()) {
            return Optional.empty();
        }
        RoomAssignment assignment = current.getFirst();
        Room room = roomRepository.findById(assignment.getRoomId()).orElse(null);
        String roomNo = room == null ? null : room.getRoomNo();
        if (room == null || room.getRoomTypeId() != roomTypeId) {
            return Optional.of(new AssignmentPreview(roomNo, Effect.RELEASE, ReleaseReason.TYPE_CHANGED, null));
        }
        LocalDate conflictDate = conflictDate(room, reservationId, checkInDate, checkOutDate);
        if (current.size() != 1 || !room.isActive() || conflictDate != null) {
            return Optional.of(new AssignmentPreview(roomNo, Effect.RELEASE, ReleaseReason.CONFLICT, conflictDate));
        }
        boolean sameDates = assignment.getStartDate().equals(checkInDate)
                && assignment.getEndDate().equals(checkOutDate);
        return Optional.of(new AssignmentPreview(roomNo, sameDates ? Effect.KEEP : Effect.MOVE_DATES, null, null));
    }

    private LocalDate conflictDate(Room room, long reservationId, LocalDate checkInDate, LocalDate checkOutDate) {
        LocalDate outOfOrder = roomOutOfOrderRepository
                .findFirstOverlapping(room.getId(), checkInDate, checkOutDate.minusDays(1))
                .map(RoomOutOfOrder::getStartDate)
                .map(start -> start.isBefore(checkInDate) ? checkInDate : start)
                .orElse(null);
        LocalDate assigned = roomAssignmentRepository.findValidOverlapping(checkInDate, checkOutDate).stream()
                .filter(other -> other.getRoomId() == room.getId() && other.getReservationId() != reservationId)
                .map(other -> other.getStartDate().isBefore(checkInDate) ? checkInDate : other.getStartDate())
                .min(Comparator.naturalOrder())
                .orElse(null);
        if (outOfOrder == null || assigned == null) {
            return outOfOrder != null ? outOfOrder : assigned;
        }
        return outOfOrder.isBefore(assigned) ? outOfOrder : assigned;
    }
}
