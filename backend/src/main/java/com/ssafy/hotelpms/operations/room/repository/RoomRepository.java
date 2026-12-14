package com.ssafy.hotelpms.operations.room.repository;

import com.ssafy.hotelpms.operations.room.domain.Room;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, Long> {

    List<Room> findAllByOrderByFloorDescRoomNoAsc();

    // 체크아웃 당일 투숙 중 여부는 stay로만 알 수 있음
    @Query(value = """
            SELECT DISTINCT ra.room_id
            FROM room_assignment ra
            LEFT JOIN stay s ON s.reservation_id = ra.reservation_id
            WHERE ra.released_at IS NULL
              AND (ra.end_date > :businessDate
                   OR (ra.end_date = :businessDate
                       AND s.checked_in_at IS NOT NULL AND s.checked_out_at IS NULL))
            """, nativeQuery = true)
    List<Long> findRoomIdsWithFutureAssignment(@Param("businessDate") LocalDate businessDate);
}
