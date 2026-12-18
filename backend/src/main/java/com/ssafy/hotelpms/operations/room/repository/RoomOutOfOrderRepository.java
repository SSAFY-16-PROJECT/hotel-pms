package com.ssafy.hotelpms.operations.room.repository;

import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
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

    @Query("""
            SELECT o FROM RoomOutOfOrder o
            WHERE o.roomId = :roomId AND o.releasedAt IS NULL
              AND o.startDate <= :endDate AND o.endDate >= :startDate
            ORDER BY o.startDate
            LIMIT 1
            """)
    Optional<RoomOutOfOrder> findFirstOverlapping(@Param("roomId") long roomId,
            @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    @Query("""
            SELECT o FROM RoomOutOfOrder o
            WHERE o.releasedAt IS NULL AND o.startDate <= :lastDate AND o.endDate >= :startDate
            ORDER BY o.roomId, o.startDate
            """)
    List<RoomOutOfOrder> findOverlapping(@Param("startDate") LocalDate startDate,
            @Param("lastDate") LocalDate lastDate);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM RoomOutOfOrder o WHERE o.id = :id")
    Optional<RoomOutOfOrder> findByIdForUpdate(@Param("id") long id);
}
