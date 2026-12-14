package com.ssafy.hotelpms.operations.room.controller;

import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.room.dto.RoomResponse;
import com.ssafy.hotelpms.operations.room.service.RoomService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomController {

    private final RoomService roomService;

    @GetMapping
    public BaseResponse<List<RoomResponse>> findRooms() {
        return BaseResponse.success(roomService.findRooms());
    }
}
