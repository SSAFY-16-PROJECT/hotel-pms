package com.ssafy.hotelpms.sales.rate.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.sales.rate.dto.RateBulkPreviewResponse;
import com.ssafy.hotelpms.sales.rate.dto.RateBulkRequest;
import com.ssafy.hotelpms.sales.rate.dto.RateBulkResponse;
import com.ssafy.hotelpms.sales.rate.service.RateBulkService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rates/bulk")
@RequiredArgsConstructor
public class RateBulkController {

    private final RateBulkService rateBulkService;

    @PostMapping("/preview")
    public BaseResponse<RateBulkPreviewResponse> preview(@RequestBody @Valid RateBulkRequest request) {
        return BaseResponse.success(rateBulkService.preview(request));
    }

    @PostMapping
    public BaseResponse<RateBulkResponse> apply(
            @CurrentUser LoginUser user, @RequestBody @Valid RateBulkRequest request) {
        return BaseResponse.success(rateBulkService.apply(user.id(), request));
    }
}
