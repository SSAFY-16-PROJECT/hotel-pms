package com.ssafy.hotelpms.operations.guest.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.common.response.PageResponse;
import com.ssafy.hotelpms.operations.guest.dto.GuestContactResponse;
import com.ssafy.hotelpms.operations.guest.dto.GuestDetailResponse;
import com.ssafy.hotelpms.operations.guest.dto.GuestListItem;
import com.ssafy.hotelpms.operations.guest.dto.UpdateGuestRequest;
import com.ssafy.hotelpms.operations.guest.service.GuestService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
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

    @PutMapping("/{id}")
    public BaseResponse<GuestDetailResponse> updateGuest(
            @CurrentUser LoginUser user, @PathVariable long id, @RequestBody @Valid UpdateGuestRequest request) {
        return BaseResponse.success(guestService.updateGuest(user.id(), id, request));
    }

    @GetMapping("/{id}/contact")
    public BaseResponse<GuestContactResponse> findContact(@CurrentUser LoginUser user, @PathVariable long id) {
        return BaseResponse.success(guestService.findContact(user.id(), id));
    }
}
