package com.ssafy.hotelpms.operations.guest.controller;

import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.common.response.PageResponse;
import com.ssafy.hotelpms.operations.guest.dto.GuestDetailResponse;
import com.ssafy.hotelpms.operations.guest.dto.GuestListItem;
import com.ssafy.hotelpms.operations.guest.service.GuestService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/guests")
@RequiredArgsConstructor
public class GuestController {

    private final GuestService guestService;

    @GetMapping
    public BaseResponse<PageResponse<GuestListItem>> findGuests(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return BaseResponse.success(guestService.findGuests(q, page, size));
    }

    @GetMapping("/{id}")
    public BaseResponse<GuestDetailResponse> findGuest(@PathVariable long id) {
        return BaseResponse.success(guestService.findGuest(id));
    }
}
