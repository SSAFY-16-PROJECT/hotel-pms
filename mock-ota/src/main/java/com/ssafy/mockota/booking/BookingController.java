package com.ssafy.mockota.booking;

import com.ssafy.mockota.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping
    public ApiResponse<BookingResponse> create(@Valid @RequestBody BookingCreateRequest request) {
        return ApiResponse.ok(bookingService.create(request, true).booking());
    }

    @GetMapping("/{otaReservationNo}")
    public ApiResponse<BookingResponse> get(@PathVariable String otaReservationNo) {
        return ApiResponse.ok(bookingService.get(otaReservationNo));
    }

    @PostMapping("/{otaReservationNo}/cancel")
    public ApiResponse<BookingResponse> cancel(@PathVariable String otaReservationNo,
                                               @Valid @RequestBody BookingCancelRequest request) {
        return ApiResponse.ok(bookingService.cancel(otaReservationNo, request));
    }
}
