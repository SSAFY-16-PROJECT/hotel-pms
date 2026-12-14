package com.ssafy.hotelpms.common.setting.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.dto.UpdateHotelSettingRequest;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/settings/hotel")
public class HotelSettingController {

    private final HotelSettingService hotelSettingService;

    public HotelSettingController(HotelSettingService hotelSettingService) {
        this.hotelSettingService = hotelSettingService;
    }

    @GetMapping
    public BaseResponse<HotelSettingResponse> get() {
        return BaseResponse.success(hotelSettingService.get());
    }

    @PutMapping
    public BaseResponse<HotelSettingResponse> update(
            @CurrentUser LoginUser user, @RequestBody @Valid UpdateHotelSettingRequest body) {
        return BaseResponse.success(hotelSettingService.update(user.id(), body));
    }
}
