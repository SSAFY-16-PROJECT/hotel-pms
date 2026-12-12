package com.ssafy.hotelpms.common.audit.repository;

import com.ssafy.hotelpms.common.audit.domain.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
}
