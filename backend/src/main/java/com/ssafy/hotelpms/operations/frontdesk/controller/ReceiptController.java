package com.ssafy.hotelpms.operations.frontdesk.controller;

import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.frontdesk.dto.ReceiptResponse;
import com.ssafy.hotelpms.operations.frontdesk.service.ReceiptService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/folios/{id}")
@RequiredArgsConstructor
public class ReceiptController {

    private final ReceiptService receiptService;

    @GetMapping("/receipt")
    public BaseResponse<ReceiptResponse> findReceipt(@PathVariable long id) {
        return BaseResponse.success(receiptService.findReceipt(id));
    }
}
