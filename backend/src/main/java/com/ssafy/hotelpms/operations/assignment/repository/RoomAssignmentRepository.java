package com.ssafy.hotelpms.operations.assignment.repository;

import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomAssignmentRepository extends JpaRepository<RoomAssignment, Long> {

    // 배정 [start, end)와 고장 [start, end]의 겹침
    @Query("""
            SELECT a FROM RoomAssignment a
            WHERE a.roomId = :roomId AND a.releasedAt IS NULL
              AND a.startDate <= :lastDate AND a.endDate > :startDate
            ORDER BY a.startDate
            """)
    List<RoomAssignment> findOverlappingOutOfOrder(@Param("roomId") long roomId,
            @Param("startDate") LocalDate startDate, @Param("lastDate") LocalDate lastDate);
}
