package com.ssafy.hotelpms.ai.proposal.hkassign.controller;

import com.ssafy.hotelpms.ai.proposal.hkassign.dto.HkAssignRunResponse;
import com.ssafy.hotelpms.ai.proposal.hkassign.service.HkAutoAssignService;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class HkAssignProposalController {

    private final HkAutoAssignService hkAutoAssignService;

    @PostMapping("/hk-assignments")
    public BaseResponse<HkAssignRunResponse> propose(@CurrentUser LoginUser user) {
        return BaseResponse.success(hkAutoAssignService.propose(user.id()));
    }
}
