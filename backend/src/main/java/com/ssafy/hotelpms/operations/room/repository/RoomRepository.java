package com.ssafy.hotelpms.operations.room.repository;

import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, Long> {

    List<Room> findAllByOrderByFloorDescRoomNoAsc();

    List<Room> findByRoomTypeIdInAndActiveTrue(Collection<Long> roomTypeIds);

    long countByActiveTrue();

    @Query("SELECT r.id FROM Room r WHERE r.active = true AND r.hkStatus = :hkStatus")
    List<Long> findActiveIdsByHkStatus(@Param("hkStatus") HkStatus hkStatus);

    boolean existsByRoomNo(String roomNo);

    Optional<Room> findByRoomNo(String roomNo);

    boolean existsByRoomNoAndIdNot(String roomNo, long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Room r WHERE r.id = :id")
    Optional<Room> findByIdForUpdate(@Param("id") long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Room r WHERE r.id IN :ids ORDER BY r.id")
    List<Room> findAllByIdForUpdate(@Param("ids") Collection<Long> ids);

    // 체크아웃 당일 투숙 중 여부는 stay로만 알 수 있음
    @Query(value = """
            SELECT DISTINCT ra.room_id
            FROM room_assignment ra
            LEFT JOIN stay s ON s.reservation_id = ra.reservation_id
            WHERE ra.released_at IS NULL
              AND (ra.end_date > :businessDate
                   OR (ra.end_date = :businessDate
                       AND s.checked_in_at IS NOT NULL AND s.checked_out_at IS NULL
                       AND NOT EXISTS (
                           SELECT 1 FROM room_assignment later
                           WHERE later.reservation_id = ra.reservation_id AND later.released_at IS NULL
                             AND later.start_date >= ra.end_date)))
            """, nativeQuery = true)
    List<Long> findRoomIdsWithFutureAssignment(@Param("businessDate") LocalDate businessDate);

    @Query(value = """
            SELECT EXISTS (
                SELECT 1
                FROM room_assignment ra
                LEFT JOIN stay s ON s.reservation_id = ra.reservation_id
                WHERE ra.room_id = :roomId
                  AND ra.released_at IS NULL
                  AND (ra.end_date > :businessDate
                       OR (ra.end_date = :businessDate
                           AND s.checked_in_at IS NOT NULL AND s.checked_out_at IS NULL
                           AND NOT EXISTS (
                               SELECT 1 FROM room_assignment later
                               WHERE later.reservation_id = ra.reservation_id AND later.released_at IS NULL
                                 AND later.start_date >= ra.end_date))))
            """, nativeQuery = true)
    boolean existsFutureAssignment(@Param("roomId") long roomId, @Param("businessDate") LocalDate businessDate);
}
