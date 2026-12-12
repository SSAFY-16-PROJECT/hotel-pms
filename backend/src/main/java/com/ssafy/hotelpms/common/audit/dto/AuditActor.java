package com.ssafy.hotelpms.common.audit.dto;

import com.ssafy.hotelpms.common.audit.domain.ActorType;

public record AuditActor(ActorType type, Long id) {

    public AuditActor {
        boolean needsId = type == ActorType.USER || type == ActorType.SYSTEM;
        if (needsId != (id != null)) {
            throw new IllegalArgumentException(type + " actor id mismatch: " + id);
        }
    }

    public static AuditActor user(long id) {
        return new AuditActor(ActorType.USER, id);
    }

    public static AuditActor system(long id) {
        return new AuditActor(ActorType.SYSTEM, id);
    }

    public static AuditActor ota() {
        return new AuditActor(ActorType.OTA, null);
    }

    public static AuditActor ai() {
        return new AuditActor(ActorType.AI, null);
    }
}
