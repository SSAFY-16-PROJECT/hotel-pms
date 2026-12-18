package com.ssafy.hotelpms.operations.assignment.repository;

import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomAssignmentRepository extends JpaRepository<RoomAssignment, Long> {

    // 배정은 끝 날짜 제외, 고장은 포함
    @Query("""
            SELECT a FROM RoomAssignment a
            WHERE a.roomId = :roomId AND a.releasedAt IS NULL
              AND a.startDate <= :lastDate AND a.endDate > :startDate
            ORDER BY a.startDate
            """)
    List<RoomAssignment> findOverlappingOutOfOrder(@Param("roomId") long roomId,
            @Param("startDate") LocalDate startDate, @Param("lastDate") LocalDate lastDate);

    // 배정끼리: 둘 다 끝 날짜 제외
    @Query("""
            SELECT a FROM RoomAssignment a
            WHERE a.releasedAt IS NULL AND a.startDate < :endDate AND a.endDate > :startDate
            ORDER BY a.roomId, a.startDate
            """)
    List<RoomAssignment> findValidOverlapping(@Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query("""
            SELECT a FROM RoomAssignment a
            WHERE a.reservationId = :reservationId AND a.releasedAt IS NULL
            ORDER BY a.startDate
            """)
    List<RoomAssignment> findValidByReservationId(@Param("reservationId") long reservationId);

    // 예약별 마지막 유효 배정 호실
    @Query(value = """
            SELECT DISTINCT ON (ra.reservation_id) ra.reservation_id AS reservationId, r.room_no AS roomNo
            FROM room_assignment ra
            JOIN room r ON r.id = ra.room_id
            WHERE ra.reservation_id IN (:reservationIds) AND ra.released_at IS NULL
            ORDER BY ra.reservation_id, ra.start_date DESC
            """, nativeQuery = true)
    List<LastRoom> findLastRooms(@Param("reservationIds") Collection<Long> reservationIds);

    interface LastRoom {

        Long getReservationId();

        String getRoomNo();
    }
}
