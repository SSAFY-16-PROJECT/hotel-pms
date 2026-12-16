package com.ssafy.hotelpms.operations.folio.controller;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.folio.dto.AddFolioItemRequest;
import com.ssafy.hotelpms.operations.folio.dto.AdjustmentRequest;
import com.ssafy.hotelpms.operations.folio.dto.FolioItemResult;
import com.ssafy.hotelpms.operations.folio.dto.FolioResponse;
import com.ssafy.hotelpms.operations.folio.dto.PaymentRequest;
import com.ssafy.hotelpms.operations.folio.dto.RefundRequest;
import com.ssafy.hotelpms.operations.folio.service.FolioCommandService;
import com.ssafy.hotelpms.operations.folio.service.FolioQueryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 경로: 조회는 예약 id, 입력은 폴리오 id(OP-15~19)
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FolioController {

    private final FolioQueryService folioQueryService;
    private final FolioCommandService folioCommandService;

    @GetMapping("/reservations/{id}/folio")
    public BaseResponse<FolioResponse> findFolio(@PathVariable long id) {
        return BaseResponse.success(folioQueryService.findFolio(id));
    }

    @PostMapping("/folios/{id}/items")
    public BaseResponse<FolioItemResult> addItem(@CurrentUser LoginUser user, @PathVariable long id,
            @RequestBody @Valid AddFolioItemRequest request) {
        return BaseResponse.success(folioCommandService.addItem(user, id, request));
    }

    @PostMapping("/folios/{id}/payments")
    public BaseResponse<FolioItemResult> recordPayment(@CurrentUser LoginUser user, @PathVariable long id,
            @RequestBody @Valid PaymentRequest request) {
        return BaseResponse.success(folioCommandService.recordPayment(user, id, request));
    }

    @PostMapping("/folios/{id}/refunds")
    public BaseResponse<FolioItemResult> recordRefund(@CurrentUser LoginUser user, @PathVariable long id,
            @RequestBody @Valid RefundRequest request) {
        return BaseResponse.success(folioCommandService.recordRefund(user, id, request));
    }

    @PostMapping("/folios/{id}/adjustments")
    public BaseResponse<FolioItemResult> adjust(@CurrentUser LoginUser user, @PathVariable long id,
            @RequestBody @Valid AdjustmentRequest request) {
        return BaseResponse.success(folioCommandService.adjust(user, id, request));
    }
}
