package com.ssafy.hotelpms.sales.roomtype.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.sales.roomtype.dto.CreateRoomTypeRequest;
import com.ssafy.hotelpms.sales.roomtype.dto.RoomTypeResponse;
import com.ssafy.hotelpms.sales.roomtype.dto.UpdateRoomTypeRequest;
import com.ssafy.hotelpms.sales.roomtype.service.RoomTypeService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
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

    @PostMapping
    public BaseResponse<RoomTypeResponse> createRoomType(
            @CurrentUser LoginUser user, @RequestBody @Valid CreateRoomTypeRequest request) {
        return BaseResponse.success(roomTypeService.createRoomType(user.id(), request));
    }

    @PutMapping("/{id}")
    public BaseResponse<RoomTypeResponse> updateRoomType(
            @CurrentUser LoginUser user, @PathVariable long id, @RequestBody @Valid UpdateRoomTypeRequest request) {
        return BaseResponse.success(roomTypeService.updateRoomType(user.id(), id, request));
    }
}
