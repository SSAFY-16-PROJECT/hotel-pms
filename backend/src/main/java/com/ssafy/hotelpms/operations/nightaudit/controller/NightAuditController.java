package com.ssafy.hotelpms.operations.nightaudit.controller;

import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditRunResponse;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse;
import com.ssafy.hotelpms.operations.nightaudit.dto.RunNightAuditRequest;
import com.ssafy.hotelpms.operations.nightaudit.service.NightAuditCheckService;
import com.ssafy.hotelpms.operations.nightaudit.service.NightAuditRunService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/night-audit")
@RequiredArgsConstructor
public class NightAuditController {

    private final NightAuditCheckService nightAuditCheckService;
    private final NightAuditRunService nightAuditRunService;

    @GetMapping("/status")
    public BaseResponse<NightAuditStatusResponse> findStatus() {
        return BaseResponse.success(nightAuditCheckService.findStatus());
    }

    @PostMapping("/run")
    public BaseResponse<NightAuditRunResponse> run(@CurrentUser LoginUser user,
            @Valid @RequestBody RunNightAuditRequest request) {
        return BaseResponse.success(nightAuditRunService.run(request, user.id()));
    }
}
