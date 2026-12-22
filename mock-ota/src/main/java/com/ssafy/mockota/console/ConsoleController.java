package com.ssafy.mockota.console;

import com.ssafy.mockota.ari.AriRepository.ProductAri;
import com.ssafy.mockota.common.ApiResponse;
import com.ssafy.mockota.console.ConsoleResponses.MessageDetail;
import com.ssafy.mockota.console.ConsoleResponses.Page;
import com.ssafy.mockota.console.ConsoleResponses.Product;
import com.ssafy.mockota.console.ConsoleResponses.Settings;
import com.ssafy.mockota.notif.SendLogResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/console")
public class ConsoleController {

    private final ConsoleService consoleService;

    public ConsoleController(ConsoleService consoleService) {
        this.consoleService = consoleService;
    }

    @GetMapping("/settings")
    public ApiResponse<Settings> settings() {
        return ApiResponse.ok(consoleService.settings());
    }

    @GetMapping("/products")
    public ApiResponse<List<Product>> products() {
        return ApiResponse.ok(consoleService.products());
    }

    @GetMapping("/ari")
    public ApiResponse<List<ProductAri>> ari(@RequestParam(required = false) LocalDate stayDate) {
        return ApiResponse.ok(consoleService.ari(stayDate));
    }

    @GetMapping("/messages")
    public ApiResponse<Page<SendLogResponse>> messages(
            @RequestParam(required = false) LocalDate date,
            @RequestParam(required = false) String otaReservationNo,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return ApiResponse.ok(consoleService.messages(date, otaReservationNo, page, size));
    }

    @GetMapping("/messages/{messageId}")
    public ApiResponse<MessageDetail> message(@PathVariable UUID messageId) {
        return ApiResponse.ok(consoleService.message(messageId));
    }

    @PostMapping("/messages/{messageId}/resend")
    public ApiResponse<SendLogResponse> resend(@PathVariable UUID messageId) {
        return ApiResponse.ok(consoleService.resend(messageId));
    }

    @PostMapping("/concurrent-bookings")
    public ApiResponse<ConcurrentBookingResponse> concurrent(@Valid @RequestBody ConcurrentBookingRequest request) {
        return ApiResponse.ok(consoleService.concurrent(request));
    }
}
