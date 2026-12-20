package com.ssafy.hotelpms.operations.housekeeping.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingTaskListResponse;
import com.ssafy.hotelpms.operations.housekeeping.dto.TaskAssignmentRequest;
import com.ssafy.hotelpms.operations.housekeeping.dto.TaskAssignmentResponse;
import com.ssafy.hotelpms.operations.housekeeping.service.HousekeepingAssignmentService;
import com.ssafy.hotelpms.operations.housekeeping.service.HousekeepingTaskQueryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/housekeeping/tasks")
@RequiredArgsConstructor
public class HousekeepingTaskController {

    private final HousekeepingTaskQueryService housekeepingTaskQueryService;
    private final HousekeepingAssignmentService housekeepingAssignmentService;

    @GetMapping
    public BaseResponse<HousekeepingTaskListResponse> findTasks(@RequestParam(required = false) LocalDate date) {
        return BaseResponse.success(housekeepingTaskQueryService.findTasks(date));
    }

    @PutMapping("/assignments")
    public BaseResponse<TaskAssignmentResponse> saveAssignments(
            @CurrentUser LoginUser user, @RequestBody @NotEmpty List<@Valid TaskAssignmentRequest> requests) {
        return BaseResponse.success(housekeepingAssignmentService.save(user.id(), requests));
    }
}
