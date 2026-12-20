package com.ssafy.hotelpms.operations.room.controller;

import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.room.dto.RoomStatusResponse;
import com.ssafy.hotelpms.operations.room.service.RoomStatusService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomStatusController {

    private final RoomStatusService roomStatusService;

    @GetMapping("/status")
    public BaseResponse<RoomStatusResponse> findStatus() {
        return BaseResponse.success(roomStatusService.findStatus());
    }
}
