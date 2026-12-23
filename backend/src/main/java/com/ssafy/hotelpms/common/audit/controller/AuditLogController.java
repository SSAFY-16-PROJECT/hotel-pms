package com.ssafy.hotelpms.common.audit.controller;

import com.ssafy.hotelpms.common.audit.dto.AuditLogItem;
import com.ssafy.hotelpms.common.audit.dto.AuditLogSearchQuery;
import com.ssafy.hotelpms.common.audit.service.AuditLogQueryService;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.common.response.PageResponse;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/audit-logs")
public class AuditLogController {

    private final AuditLogQueryService auditLogQueryService;

    @GetMapping
    public BaseResponse<PageResponse<AuditLogItem>> search(
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String actorType,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) Long targetId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return BaseResponse.success(auditLogQueryService.search(new AuditLogSearchQuery(
                from, to, actorType, actorId, action, targetType, targetId, page, size)));
    }
}
