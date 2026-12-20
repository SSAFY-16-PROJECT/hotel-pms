package com.ssafy.hotelpms.operations.room.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.room.dto.ChangeHkStatusRequest;
import com.ssafy.hotelpms.operations.room.dto.HkStatusResponse;
import com.ssafy.hotelpms.operations.room.dto.RoomStatusResponse;
import com.ssafy.hotelpms.operations.room.service.HkStatusService;
import com.ssafy.hotelpms.operations.room.service.RoomStatusService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomStatusController {

    private final RoomStatusService roomStatusService;
    private final HkStatusService hkStatusService;

    @GetMapping("/status")
    public BaseResponse<RoomStatusResponse> findStatus() {
        return BaseResponse.success(roomStatusService.findStatus());
    }

    @PatchMapping("/{id}/hk-status")
    public BaseResponse<HkStatusResponse> changeHkStatus(
            @CurrentUser LoginUser user, @PathVariable long id, @RequestBody @Valid ChangeHkStatusRequest request) {
        return BaseResponse.success(hkStatusService.change(user.id(), id, request));
    }
}
