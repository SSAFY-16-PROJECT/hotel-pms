package com.ssafy.hotelpms.sales.reservation.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationCreateRequest;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationCreateResponse;
import com.ssafy.hotelpms.sales.reservation.service.ReservationCreateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationCreateService reservationCreateService;

    @PostMapping
    public BaseResponse<ReservationCreateResponse> create(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @CurrentUser LoginUser user, @RequestBody @Valid ReservationCreateRequest request) {
        return BaseResponse.success(reservationCreateService.create(idempotencyKey, request, user.id()));
    }
}
