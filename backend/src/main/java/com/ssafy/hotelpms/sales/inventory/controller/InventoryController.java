package com.ssafy.hotelpms.sales.inventory.controller;

import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.sales.inventory.dto.InventoryCalendarResponse;
import com.ssafy.hotelpms.sales.inventory.service.InventoryCalendarService;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/inventory")
@RequiredArgsConstructor
public class InventoryController {

    private final InventoryCalendarService inventoryCalendarService;

    @GetMapping
    public BaseResponse<InventoryCalendarResponse> findCalendar(
            @RequestParam String type,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        return BaseResponse.success(inventoryCalendarService.findCalendar(type, from, to));
    }
}
