package com.ssafy.hotelpms.operations.room.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.room.dto.CreateRoomRequest;
import com.ssafy.hotelpms.operations.room.dto.RoomResponse;
import com.ssafy.hotelpms.operations.room.dto.UpdateRoomRequest;
import com.ssafy.hotelpms.operations.room.service.RoomService;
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
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomController {

    private final RoomService roomService;

    @GetMapping
    public BaseResponse<List<RoomResponse>> findRooms() {
        return BaseResponse.success(roomService.findRooms());
    }

    @PostMapping
    public BaseResponse<RoomResponse> createRoom(
            @CurrentUser LoginUser user, @RequestBody @Valid CreateRoomRequest request) {
        return BaseResponse.success(roomService.createRoom(user.id(), request));
    }

    @PutMapping("/{id}")
    public BaseResponse<RoomResponse> updateRoom(
            @CurrentUser LoginUser user, @PathVariable long id, @RequestBody @Valid UpdateRoomRequest request) {
        return BaseResponse.success(roomService.updateRoom(user.id(), id, request));
    }
}
