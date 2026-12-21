package com.ssafy.hotelpms.operations.nightaudit.controller;

import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse;
import com.ssafy.hotelpms.operations.nightaudit.service.NightAuditCheckService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/night-audit")
@RequiredArgsConstructor
public class NightAuditController {

    private final NightAuditCheckService nightAuditCheckService;

    @GetMapping("/status")
    public BaseResponse<NightAuditStatusResponse> findStatus() {
        return BaseResponse.success(nightAuditCheckService.findStatus());
    }
}
