package com.ssafy.hotelpms.sales.rate.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.sales.rate.dto.CreateRatePlanRequest;
import com.ssafy.hotelpms.sales.rate.dto.RatePlanResponse;
import com.ssafy.hotelpms.sales.rate.dto.UpdateRatePlanRequest;
import com.ssafy.hotelpms.sales.rate.service.RatePlanService;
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
@RequestMapping("/api/rate-plans")
@RequiredArgsConstructor
public class RatePlanController {

    private final RatePlanService ratePlanService;

    @GetMapping
    public BaseResponse<List<RatePlanResponse>> findRatePlans() {
        return BaseResponse.success(ratePlanService.findRatePlans());
    }

    @PostMapping
    public BaseResponse<RatePlanResponse> createRatePlan(
            @CurrentUser LoginUser user, @RequestBody @Valid CreateRatePlanRequest request) {
        return BaseResponse.success(ratePlanService.createRatePlan(user.id(), request));
    }

    @PutMapping("/{id}")
    public BaseResponse<RatePlanResponse> updateRatePlan(
            @CurrentUser LoginUser user, @PathVariable long id, @RequestBody @Valid UpdateRatePlanRequest request) {
        return BaseResponse.success(ratePlanService.updateRatePlan(user.id(), id, request));
    }
}
