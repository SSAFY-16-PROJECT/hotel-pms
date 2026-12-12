package com.ssafy.hotelpms.common.audit.service;

import com.ssafy.hotelpms.common.audit.domain.AuditLog;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.repository.AuditLogRepository;
import com.ssafy.hotelpms.common.privacy.PersonalInfoMasker;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@Service
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;
    private final JsonMapper jsonMapper;

    public AuditLogService(AuditLogRepository auditLogRepository, JsonMapper jsonMapper) {
        this.auditLogRepository = auditLogRepository;
        this.jsonMapper = jsonMapper;
    }

    @Transactional
    public void record(AuditEntry entry) {
        auditLogRepository.save(new AuditLog(
                entry.actor(),
                entry.action(),
                entry.targetType(),
                entry.targetId(),
                toMaskedJson(entry.before()),
                toMaskedJson(entry.after()),
                entry.reason(),
                OffsetDateTime.now()));
    }

    private String toMaskedJson(Object value) {
        if (value == null) {
            return null;
        }
        JsonNode node = jsonMapper.valueToTree(value);
        mask(node);
        return jsonMapper.writeValueAsString(node);
    }

    private void mask(JsonNode node) {
        if (node instanceof ObjectNode object) {
            for (String name : List.copyOf(object.propertyNames())) {
                JsonNode value = object.get(name);
                if (value.isString()) {
                    object.put(name, maskByName(name, value.stringValue()));
                }
            }
        }
        node.values().forEach(this::mask);
    }

    private String maskByName(String name, String value) {
        String key = name.toLowerCase(Locale.ROOT);
        if (key.contains("phone")) {
            return PersonalInfoMasker.maskPhone(value);
        }
        if (key.contains("email")) {
            return PersonalInfoMasker.maskEmail(value);
        }
        return value;
    }
}
