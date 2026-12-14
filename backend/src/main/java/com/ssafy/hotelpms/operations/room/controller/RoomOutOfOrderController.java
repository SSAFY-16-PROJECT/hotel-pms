package com.ssafy.hotelpms.operations.room.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.room.dto.CreateOutOfOrderRequest;
import com.ssafy.hotelpms.operations.room.dto.OutOfOrderImpactResponse;
import com.ssafy.hotelpms.operations.room.dto.OutOfOrderReleaseResponse;
import com.ssafy.hotelpms.operations.room.dto.OutOfOrderResponse;
import com.ssafy.hotelpms.operations.room.service.RoomOutOfOrderService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rooms/{id}/out-of-order")
@RequiredArgsConstructor
public class RoomOutOfOrderController {

    private final RoomOutOfOrderService roomOutOfOrderService;

    // 날짜가 비어도 칸별 오류를 주려고 필수로 두지 않고 서비스에서 검사한다
    @GetMapping("/impact")
    public BaseResponse<OutOfOrderImpactResponse> findImpact(@PathVariable long id,
            @RequestParam(required = false) LocalDate startDate, @RequestParam(required = false) LocalDate endDate) {
        return BaseResponse.success(roomOutOfOrderService.findImpact(id, startDate, endDate));
    }

    @PostMapping
    public BaseResponse<OutOfOrderResponse> register(@CurrentUser LoginUser user, @PathVariable long id,
            @RequestBody @Valid CreateOutOfOrderRequest request) {
        return BaseResponse.success(roomOutOfOrderService.register(user.id(), id, request));
    }

    @PostMapping("/{oooId}/release")
    public BaseResponse<OutOfOrderReleaseResponse> release(@CurrentUser LoginUser user, @PathVariable long id,
            @PathVariable long oooId) {
        return BaseResponse.success(roomOutOfOrderService.release(user.id(), id, oooId));
    }
}
