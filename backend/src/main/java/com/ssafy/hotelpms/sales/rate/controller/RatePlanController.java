package com.ssafy.hotelpms.sales.rate.controller;

import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.sales.rate.dto.RatePlanResponse;
import com.ssafy.hotelpms.sales.rate.service.RatePlanService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rate-plans")
@RequiredArgsConstructor
public class RatePlanController {

    private final RatePlanService ratePlanService;

    @GetMapping
    public BaseResponse<List<RatePlanResponse>> findRatePlans() {
        return BaseResponse.success(ratePlanService.findRatePlans());
    }
}
