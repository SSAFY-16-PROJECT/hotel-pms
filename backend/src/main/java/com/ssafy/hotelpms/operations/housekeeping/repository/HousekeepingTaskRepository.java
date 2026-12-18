package com.ssafy.hotelpms.operations.housekeeping.repository;

import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HousekeepingTaskRepository extends JpaRepository<HousekeepingTask, Long> {

    @Query("""
            SELECT t FROM HousekeepingTask t
            WHERE t.businessDate = :businessDate
              AND t.status IN (com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus.UNASSIGNED,
                               com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus.ASSIGNED,
                               com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus.IN_PROGRESS)
            ORDER BY t.id
            """)
    List<HousekeepingTask> findOpenByBusinessDate(@Param("businessDate") LocalDate businessDate);

    Optional<HousekeepingTask> findFirstByRoomIdAndStatusOrderByDoneAtDesc(long roomId,
            HousekeepingTaskStatus status);
}
