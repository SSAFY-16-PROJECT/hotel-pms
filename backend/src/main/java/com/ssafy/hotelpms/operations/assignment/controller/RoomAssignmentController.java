package com.ssafy.hotelpms.operations.assignment.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.assignment.dto.AssignRoomCommand;
import com.ssafy.hotelpms.operations.assignment.dto.AssignRoomRequest;
import com.ssafy.hotelpms.operations.assignment.dto.AssignRoomResponse;
import com.ssafy.hotelpms.operations.assignment.dto.ChangeRoomRequest;
import com.ssafy.hotelpms.operations.assignment.dto.ChangeRoomResponse;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse;
import com.ssafy.hotelpms.operations.assignment.service.RoomAssignmentService;
import com.ssafy.hotelpms.operations.assignment.service.RoomCandidateService;
import com.ssafy.hotelpms.operations.assignment.service.RoomChangeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reservations/{id}")
@RequiredArgsConstructor
public class RoomAssignmentController {

    private final RoomCandidateService roomCandidateService;
    private final RoomAssignmentService roomAssignmentService;
    private final RoomChangeService roomChangeService;

    @GetMapping("/room-candidates")
    public BaseResponse<RoomCandidatesResponse> findCandidates(@PathVariable long id) {
        return BaseResponse.success(roomCandidateService.findCandidates(id));
    }

    @PutMapping("/assignment")
    public BaseResponse<AssignRoomResponse> assign(@CurrentUser LoginUser user, @PathVariable long id,
            @RequestBody @Valid AssignRoomRequest request) {
        return BaseResponse.success(roomAssignmentService.assign(
                new AssignRoomCommand(id, request.roomId(), request.version(), user.id(), null, null)));
    }

    @PostMapping("/room-change")
    public BaseResponse<ChangeRoomResponse> changeRoom(@CurrentUser LoginUser user, @PathVariable long id,
            @RequestBody @Valid ChangeRoomRequest request) {
        return BaseResponse.success(roomChangeService.change(user.id(), id, request));
    }
}
