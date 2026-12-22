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

    @Query("""
            SELECT a FROM RoomAssignment a
            WHERE a.reservationId IN :reservationIds AND a.releasedAt IS NULL
            ORDER BY a.reservationId, a.startDate
            """)
    List<RoomAssignment> findValidByReservationIds(@Param("reservationIds") Collection<Long> reservationIds);

    // 오늘 퇴실할 손님이 아직 체크아웃 전인 호실(투숙 여부는 stay로 판단). "이전 손님 퇴실 지연"
    @Query(value = """
            SELECT DISTINCT ra.room_id
            FROM room_assignment ra
            JOIN stay s ON s.reservation_id = ra.reservation_id
            WHERE ra.released_at IS NULL AND ra.end_date = :businessDate
              AND s.checked_in_at IS NOT NULL AND s.checked_out_at IS NULL
              AND NOT EXISTS (
                  SELECT 1 FROM room_assignment later
                  WHERE later.reservation_id = ra.reservation_id AND later.released_at IS NULL
                    AND later.start_date >= ra.end_date)
            """, nativeQuery = true)
    List<Long> findRoomIdsWithGuestLeaving(@Param("businessDate") LocalDate businessDate);

    // 배정 이력: 해제된 배정 포함
    List<RoomAssignment> findByReservationIdOrderByAssignedAtAscIdAsc(long reservationId);

    // 이전 손님: 오늘 퇴실할 다른 예약이 아직 체크아웃 전(투숙 여부는 stay로 판단)
    @Query(value = """
            SELECT EXISTS (
                SELECT 1
                FROM room_assignment ra
                JOIN stay s ON s.reservation_id = ra.reservation_id
                WHERE ra.room_id = :roomId AND ra.reservation_id <> :reservationId
                  AND ra.released_at IS NULL AND ra.end_date = :businessDate
                  AND s.checked_in_at IS NOT NULL AND s.checked_out_at IS NULL
                  AND NOT EXISTS (
                      SELECT 1 FROM room_assignment later
                      WHERE later.reservation_id = ra.reservation_id AND later.released_at IS NULL
                        AND later.start_date >= ra.end_date))
            """, nativeQuery = true)
    boolean isPreviousGuestStaying(@Param("roomId") long roomId, @Param("reservationId") long reservationId,
            @Param("businessDate") LocalDate businessDate);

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
