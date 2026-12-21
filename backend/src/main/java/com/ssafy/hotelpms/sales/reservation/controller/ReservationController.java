package com.ssafy.hotelpms.sales.reservation.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.sales.reservation.dto.CancelQuoteResponse;
import com.ssafy.hotelpms.sales.reservation.dto.ChangeQuoteResponse;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationCancelRequest;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationCancelResponse;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationChangeRequest;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationChangeResponse;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationCreateRequest;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationCreateResponse;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationDetailResponse;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationHistoryItem;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationListResponse;
import com.ssafy.hotelpms.sales.reservation.service.ReservationCancelService;
import com.ssafy.hotelpms.sales.reservation.service.ReservationChangeService;
import com.ssafy.hotelpms.sales.reservation.service.ReservationChangeService.ChangeInput;
import com.ssafy.hotelpms.sales.reservation.service.ReservationCreateService;
import com.ssafy.hotelpms.sales.reservation.service.ReservationQueryService;
import com.ssafy.hotelpms.sales.reservation.service.ReservationQueryService.ReservationSearchQuery;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationCreateService reservationCreateService;
    private final ReservationQueryService reservationQueryService;
    private final ReservationCancelService reservationCancelService;
    private final ReservationChangeService reservationChangeService;

    @GetMapping
    public BaseResponse<ReservationListResponse> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) Boolean unassigned,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return BaseResponse.success(reservationQueryService.search(
                new ReservationSearchQuery(q, from, to, status, source, unassigned, type, date, page, size)));
    }

    @GetMapping("/{id}")
    public BaseResponse<ReservationDetailResponse> detail(@PathVariable long id) {
        return BaseResponse.success(reservationQueryService.findDetail(id));
    }

    @GetMapping("/by-no/{reservationNo}")
    public BaseResponse<ReservationDetailResponse> detailByNo(@PathVariable String reservationNo) {
        return BaseResponse.success(reservationQueryService.findDetailByNo(reservationNo));
    }

    @GetMapping("/{id}/history")
    public BaseResponse<List<ReservationHistoryItem>> history(@PathVariable long id) {
        return BaseResponse.success(reservationQueryService.findHistory(id));
    }

    @PostMapping
    public BaseResponse<ReservationCreateResponse> create(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @CurrentUser LoginUser user, @RequestBody @Valid ReservationCreateRequest request) {
        return BaseResponse.success(reservationCreateService.create(idempotencyKey, request, user.id()));
    }

    @GetMapping("/{id}/cancel-quote")
    public BaseResponse<CancelQuoteResponse> cancelQuote(@PathVariable long id,
            @RequestParam(defaultValue = "false") boolean hotelFault) {
        return BaseResponse.success(reservationCancelService.quote(id, hotelFault));
    }

    @PostMapping("/{id}/cancel")
    public BaseResponse<ReservationCancelResponse> cancel(@PathVariable long id, @CurrentUser LoginUser user,
            @RequestBody @Valid ReservationCancelRequest request) {
        return BaseResponse.success(reservationCancelService.cancel(id, request, user.id()));
    }

    @GetMapping("/{id}/change-quote")
    public BaseResponse<ChangeQuoteResponse> changeQuote(@PathVariable long id,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate checkInDate,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate checkOutDate,
            @RequestParam int adults, @RequestParam int children, @RequestParam long roomTypeId) {
        return BaseResponse.success(reservationChangeService.quote(id,
                new ChangeInput(checkInDate, checkOutDate, adults, children, roomTypeId)));
    }

    @PatchMapping("/{id}")
    public BaseResponse<ReservationChangeResponse> change(@PathVariable long id, @CurrentUser LoginUser user,
            @RequestBody @Valid ReservationChangeRequest request) {
        return BaseResponse.success(reservationChangeService.change(id, request, user.id()));
    }
}
