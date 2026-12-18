package com.ssafy.hotelpms.operations.frontdesk.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.frontdesk.dto.CheckInRequest;
import com.ssafy.hotelpms.operations.frontdesk.dto.CheckInResponse;
import com.ssafy.hotelpms.operations.frontdesk.dto.CheckOutRequest;
import com.ssafy.hotelpms.operations.frontdesk.dto.CheckOutResponse;
import com.ssafy.hotelpms.operations.frontdesk.dto.ReservationStayResponse;
import com.ssafy.hotelpms.operations.frontdesk.service.CheckInService;
import com.ssafy.hotelpms.operations.frontdesk.service.CheckOutService;
import com.ssafy.hotelpms.operations.frontdesk.service.StayQueryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reservations/{id}")
@RequiredArgsConstructor
public class StayController {

    private final StayQueryService stayQueryService;
    private final CheckInService checkInService;
    private final CheckOutService checkOutService;

    @GetMapping("/stay")
    public BaseResponse<ReservationStayResponse> findStay(@PathVariable long id) {
        return BaseResponse.success(stayQueryService.findStay(id));
    }

    @PostMapping("/check-in")
    public BaseResponse<CheckInResponse> checkIn(@CurrentUser LoginUser user, @PathVariable long id,
            @RequestBody @Valid CheckInRequest request) {
        return BaseResponse.success(checkInService.checkIn(user.id(), id, request));
    }

    @PostMapping("/check-out")
    public BaseResponse<CheckOutResponse> checkOut(@CurrentUser LoginUser user, @PathVariable long id,
            @RequestBody @Valid CheckOutRequest request) {
        return BaseResponse.success(checkOutService.checkOut(user.id(), id, request));
    }
}
