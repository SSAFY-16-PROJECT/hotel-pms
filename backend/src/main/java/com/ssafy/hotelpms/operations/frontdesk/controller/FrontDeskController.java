package com.ssafy.hotelpms.operations.frontdesk.controller;

import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.frontdesk.dto.ArrivalItem;
import com.ssafy.hotelpms.operations.frontdesk.dto.DepartureItem;
import com.ssafy.hotelpms.operations.frontdesk.dto.FrontDeskSummaryResponse;
import com.ssafy.hotelpms.operations.frontdesk.dto.InHouseItem;
import com.ssafy.hotelpms.operations.frontdesk.service.FrontDeskQueryService;
import com.ssafy.hotelpms.operations.frontdesk.service.FrontDeskSummaryService;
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
    private final FrontDeskSummaryService frontDeskSummaryService;

    @GetMapping("/summary")
    public BaseResponse<FrontDeskSummaryResponse> findSummary() {
        return BaseResponse.success(frontDeskSummaryService.findSummary());
    }

    @GetMapping("/arrivals")
    public BaseResponse<List<ArrivalItem>> findArrivals() {
        return BaseResponse.success(frontDeskQueryService.findArrivals());
    }

    @GetMapping("/departures")
    public BaseResponse<List<DepartureItem>> findDepartures() {
        return BaseResponse.success(frontDeskQueryService.findDepartures());
    }

    @GetMapping("/in-house")
    public BaseResponse<List<InHouseItem>> findInHouse() {
        return BaseResponse.success(frontDeskQueryService.findInHouse());
    }
}
