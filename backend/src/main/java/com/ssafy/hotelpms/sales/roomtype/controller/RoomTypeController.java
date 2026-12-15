package com.ssafy.hotelpms.sales.roomtype.controller;

import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.sales.roomtype.dto.RoomTypeResponse;
import com.ssafy.hotelpms.sales.roomtype.service.RoomTypeService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/room-types")
@RequiredArgsConstructor
public class RoomTypeController {

    private final RoomTypeService roomTypeService;

    @GetMapping
    public BaseResponse<List<RoomTypeResponse>> findRoomTypes() {
        return BaseResponse.success(roomTypeService.findRoomTypes());
    }
}
