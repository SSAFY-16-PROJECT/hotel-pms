package com.ssafy.hotelpms.operations.folio.controller;

import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.operations.folio.dto.FolioResponse;
import com.ssafy.hotelpms.operations.folio.service.FolioQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 경로: 조회는 예약 id, 입력은 폴리오 id(OP-15~19)
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FolioController {

    private final FolioQueryService folioQueryService;

    @GetMapping("/reservations/{id}/folio")
    public BaseResponse<FolioResponse> findFolio(@PathVariable long id) {
        return BaseResponse.success(folioQueryService.findFolio(id));
    }
}
