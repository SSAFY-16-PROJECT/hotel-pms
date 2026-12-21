package com.ssafy.hotelpms.operations.nightaudit.repository;

import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditRun;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NightAuditRunRepository extends JpaRepository<NightAuditRun, Long> {

    Optional<NightAuditRun> findByBusinessDate(LocalDate businessDate);

    @Query(value = "SELECT * FROM night_audit_run WHERE business_date = :businessDate FOR UPDATE", nativeQuery = true)
    Optional<NightAuditRun> findByBusinessDateForUpdate(@Param("businessDate") LocalDate businessDate);

    @Modifying
    @Query(value = """
            INSERT INTO night_audit_run (business_date, trigger_type, status, run_by, attempt_count)
            VALUES (:businessDate, :triggerType, 'RUNNING', :runBy, 0)
            ON CONFLICT (business_date) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("businessDate") LocalDate businessDate, @Param("triggerType") String triggerType,
            @Param("runBy") long runBy);

    @Query(value = "SELECT set_config('lock_timeout', :timeout, true)", nativeQuery = true)
    String setLockTimeout(@Param("timeout") String timeout);

    // 실행 중 판단: 실행 기록 행이 있고 다른 트랜잭션이 잠근 상태(D-36)
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM night_audit_run WHERE business_date = :businessDate)
               AND NOT EXISTS (SELECT 1 FROM night_audit_run WHERE business_date = :businessDate
                               FOR KEY SHARE SKIP LOCKED)
            """, nativeQuery = true)
    boolean isLockedByRun(@Param("businessDate") LocalDate businessDate);
}
