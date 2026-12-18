package com.ssafy.hotelpms.sales.inventory.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.sales.inventory.dto.InventoryCalendarResponse;
import com.ssafy.hotelpms.sales.inventory.dto.InventoryUpdateResponse;
import com.ssafy.hotelpms.sales.inventory.dto.MinStayRequest;
import com.ssafy.hotelpms.sales.inventory.dto.StopSellRequest;
import com.ssafy.hotelpms.sales.inventory.service.InventoryCalendarService;
import com.ssafy.hotelpms.sales.inventory.service.InventoryCommandService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/inventory")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryCalendarService inventoryCalendarService;
    private final InventoryCommandService inventoryCommandService;

    @GetMapping
    public BaseResponse<InventoryCalendarResponse> findCalendar(
            @RequestParam String type,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        return BaseResponse.success(inventoryCalendarService.findCalendar(type, from, to));
    }

    @PutMapping("/stop-sell")
    public BaseResponse<InventoryUpdateResponse> updateStopSell(
            @CurrentUser LoginUser user, @RequestBody @Valid StopSellRequest request) {
        return BaseResponse.success(inventoryCommandService.updateStopSell(user.id(), request));
    }

    @PutMapping("/min-stay")
    public BaseResponse<InventoryUpdateResponse> updateMinStay(
            @CurrentUser LoginUser user, @RequestBody @Valid MinStayRequest request) {
        return BaseResponse.success(inventoryCommandService.updateMinStay(user.id(), request));
    }
}
