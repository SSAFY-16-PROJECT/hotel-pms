package com.ssafy.hotelpms.operations.frontdesk.controller;

import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.frontdesk.dto.ReservationStayResponse;
import com.ssafy.hotelpms.operations.frontdesk.service.StayQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/reservations/{id}")
@RequiredArgsConstructor
public class StayController {

    private final StayQueryService stayQueryService;

    @GetMapping("/stay")
    public BaseResponse<ReservationStayResponse> findStay(@PathVariable long id) {
        return BaseResponse.success(stayQueryService.findStay(id));
    }
}
