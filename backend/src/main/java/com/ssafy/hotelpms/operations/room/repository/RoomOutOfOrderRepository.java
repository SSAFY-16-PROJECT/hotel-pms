package com.ssafy.hotelpms.operations.room.repository;

import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomOutOfOrderRepository extends JpaRepository<RoomOutOfOrder, Long> {

    @Query("""
            SELECT o FROM RoomOutOfOrder o
            WHERE o.releasedAt IS NULL AND o.endDate >= :businessDate
            ORDER BY o.roomId, o.startDate
            """)
    List<RoomOutOfOrder> findCurrentOrUpcoming(@Param("businessDate") LocalDate businessDate);

    @Query("""
            SELECT o FROM RoomOutOfOrder o
            WHERE o.roomId = :roomId AND o.releasedAt IS NULL AND o.endDate >= :businessDate
            ORDER BY o.startDate
            LIMIT 1
            """)
    Optional<RoomOutOfOrder> findFirstCurrentOrUpcoming(@Param("roomId") long roomId,
            @Param("businessDate") LocalDate businessDate);
}
