package com.ssafy.hotelpms.ai.proposal.roomassign.controller;

import com.ssafy.hotelpms.ai.proposal.roomassign.dto.RoomAssignRunResponse;
import com.ssafy.hotelpms.ai.proposal.roomassign.service.RoomAutoAssignService;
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
public class RoomAssignProposalController {

    private final RoomAutoAssignService roomAutoAssignService;

    @PostMapping("/room-assignments")
    public BaseResponse<RoomAssignRunResponse> propose(@CurrentUser LoginUser user) {
        return BaseResponse.success(roomAutoAssignService.propose(user.id()));
    }
}
