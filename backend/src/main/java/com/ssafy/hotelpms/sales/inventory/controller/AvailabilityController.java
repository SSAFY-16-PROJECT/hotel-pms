package com.ssafy.hotelpms.sales.inventory.controller;

import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.sales.inventory.dto.AvailabilityResponse;
import com.ssafy.hotelpms.sales.inventory.service.AvailabilityService;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/availability")
@RequiredArgsConstructor
public class AvailabilityController {

    private final AvailabilityService availabilityService;

    @GetMapping
    public BaseResponse<AvailabilityResponse> findAvailability(
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate checkInDate,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate checkOutDate,
            @RequestParam int adults,
            @RequestParam(defaultValue = "0") int children) {
        return BaseResponse.success(availabilityService.findAvailability(checkInDate, checkOutDate, adults, children));
    }
}
