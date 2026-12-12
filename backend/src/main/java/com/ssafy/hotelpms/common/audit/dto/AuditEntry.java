package com.ssafy.hotelpms.common.audit.dto;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;

public record AuditEntry(
        AuditActor actor,
        AuditAction action,
        String targetType,
        long targetId,
        Object before,
        Object after,
        String reason) {
}
