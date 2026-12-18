package com.ssafy.hotelpms.operations.frontdesk.controller;

import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.frontdesk.dto.ArrivalItem;
import com.ssafy.hotelpms.operations.frontdesk.service.FrontDeskQueryService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// FRT-01. 행이 80개를 넘지 않아 페이지 없이 배열(10 0.6)
@RestController
@RequestMapping("/api/front-desk")
@RequiredArgsConstructor
public class FrontDeskController {

    private final FrontDeskQueryService frontDeskQueryService;

    @GetMapping("/arrivals")
    public BaseResponse<List<ArrivalItem>> findArrivals() {
        return BaseResponse.success(frontDeskQueryService.findArrivals());
    }
}
