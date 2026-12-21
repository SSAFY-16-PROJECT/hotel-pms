package com.ssafy.hotelpms.operations.housekeeping.controller;

import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.interceptor.AllowRoles;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.housekeeping.domain.SkipReason;
import com.ssafy.hotelpms.operations.housekeeping.dto.MyTaskChangeResponse;
import com.ssafy.hotelpms.operations.housekeeping.dto.MyTaskListResponse;
import com.ssafy.hotelpms.operations.housekeeping.dto.SkipTaskRequest;
import com.ssafy.hotelpms.operations.housekeeping.service.MyTaskCommandService;
import com.ssafy.hotelpms.operations.housekeeping.service.MyTaskQueryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/hk/tasks")
@RequiredArgsConstructor
@AllowRoles(Role.HOUSEKEEPING)
public class HkTaskController {

    private final MyTaskQueryService myTaskQueryService;
    private final MyTaskCommandService myTaskCommandService;

    @GetMapping
    public BaseResponse<MyTaskListResponse> findMyTasks(@CurrentUser LoginUser user) {
        return BaseResponse.success(myTaskQueryService.findMyTasks(user));
    }

    @PostMapping("/{id}/start")
    public BaseResponse<MyTaskChangeResponse> start(@CurrentUser LoginUser user, @PathVariable long id) {
        return BaseResponse.success(myTaskCommandService.start(user.id(), id));
    }

    @PostMapping("/{id}/done")
    public BaseResponse<MyTaskChangeResponse> finish(@CurrentUser LoginUser user, @PathVariable long id) {
        return BaseResponse.success(myTaskCommandService.finish(user.id(), id));
    }

    @PostMapping("/{id}/skip")
    public BaseResponse<MyTaskChangeResponse> skip(
            @CurrentUser LoginUser user, @PathVariable long id, @RequestBody @Valid SkipTaskRequest request) {
        return BaseResponse.success(myTaskCommandService.skip(user.id(), id, SkipReason.valueOf(request.reason())));
    }
}
