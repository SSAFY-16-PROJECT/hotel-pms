package com.ssafy.hotelpms.operations.housekeeping.repository;

import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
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

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT t FROM HousekeepingTask t
            WHERE t.roomId = :roomId AND t.businessDate = :businessDate
            ORDER BY t.id
            """)
    List<HousekeepingTask> findByRoomForUpdate(@Param("roomId") long roomId,
            @Param("businessDate") LocalDate businessDate);

    @Query("""
            SELECT t FROM HousekeepingTask t
            WHERE t.businessDate = :businessDate
              AND (t.status <> com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus.UNASSIGNED
                   OR EXISTS (SELECT r.id FROM Room r WHERE r.id = t.roomId AND r.active = true))
            """)
    List<HousekeepingTask> findByBusinessDate(@Param("businessDate") LocalDate businessDate);

    List<HousekeepingTask> findByBusinessDateAndStatusOrderById(LocalDate businessDate,
            HousekeepingTaskStatus status);

    List<HousekeepingTask> findByBusinessDateAndAssigneeId(LocalDate businessDate, long assigneeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM HousekeepingTask t WHERE t.id = :id")
    Optional<HousekeepingTask> findByIdForUpdate(@Param("id") long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM HousekeepingTask t WHERE t.id IN :ids ORDER BY t.id")
    List<HousekeepingTask> findAllByIdForUpdate(@Param("ids") Collection<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT t FROM HousekeepingTask t
            WHERE t.id = :taskId OR (t.businessDate = :businessDate AND t.assigneeId = :assigneeId)
            ORDER BY t.id
            """)
    List<HousekeepingTask> findWithAssigneeTasksForUpdate(@Param("taskId") long taskId,
            @Param("businessDate") LocalDate businessDate, @Param("assigneeId") long assigneeId);

    boolean existsByAssigneeIdAndStatus(long assigneeId, HousekeepingTaskStatus status);

    boolean existsByRoomIdAndStatus(long roomId, HousekeepingTaskStatus status);

    Optional<HousekeepingTask> findFirstByRoomIdAndStatusOrderByDoneAtDesc(long roomId,
            HousekeepingTaskStatus status);

    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO housekeeping_task (room_id, task_type, business_date, status, created_at, version)
            VALUES (:roomId, 'CHECKOUT', :businessDate, 'UNASSIGNED', now(), 0)
            ON CONFLICT (room_id, business_date, task_type) DO NOTHING
            """, nativeQuery = true)
    int insertCheckoutIfAbsent(@Param("roomId") long roomId, @Param("businessDate") LocalDate businessDate);

    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO housekeeping_task (room_id, task_type, business_date, status, created_at, version)
            VALUES (:roomId, 'CHECKOUT', :businessDate, 'UNASSIGNED', now(), 0)
            ON CONFLICT (room_id, business_date, task_type) DO UPDATE
            SET status = 'UNASSIGNED', assignee_id = NULL, seq = NULL, started_at = NULL, done_at = NULL,
                skip_reason = NULL, ai_proposal_id = NULL, version = housekeeping_task.version + 1
            WHERE housekeeping_task.status IN ('DONE', 'SKIPPED')
            """, nativeQuery = true)
    int insertOrReopenCheckout(@Param("roomId") long roomId, @Param("businessDate") LocalDate businessDate);

    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO housekeeping_task (room_id, task_type, business_date, status, created_at, version)
            VALUES (:roomId, 'STAYOVER', :businessDate, 'UNASSIGNED', now(), 0)
            ON CONFLICT (room_id, business_date, task_type) DO NOTHING
            """, nativeQuery = true)
    int insertStayoverIfAbsent(@Param("roomId") long roomId, @Param("businessDate") LocalDate businessDate);

    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE housekeeping_task
            SET status = 'SKIPPED', skip_reason = 'SUPERSEDED', version = version + 1
            WHERE room_id = :roomId AND business_date = :businessDate AND task_type = 'STAYOVER'
              AND status IN ('UNASSIGNED', 'ASSIGNED')
            """, nativeQuery = true)
    int supersedeStayover(@Param("roomId") long roomId, @Param("businessDate") LocalDate businessDate);
}
