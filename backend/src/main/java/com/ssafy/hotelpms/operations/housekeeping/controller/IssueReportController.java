package com.ssafy.hotelpms.operations.housekeeping.controller;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.interceptor.AllowRoles;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.housekeeping.dto.IssueReportRequest;
import com.ssafy.hotelpms.operations.housekeeping.dto.IssueReportResponse;
import com.ssafy.hotelpms.operations.housekeeping.service.IssueReportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rooms/{id}/issue-reports")
@RequiredArgsConstructor
@AllowRoles(Role.HOUSEKEEPING)
public class IssueReportController {

    private final IssueReportService issueReportService;

    @PostMapping
    public BaseResponse<IssueReportResponse> report(
            @CurrentUser LoginUser user, @PathVariable long id, @RequestBody @Valid IssueReportRequest request) {
        return BaseResponse.success(issueReportService.report(user, id, request.memo()));
    }
}
