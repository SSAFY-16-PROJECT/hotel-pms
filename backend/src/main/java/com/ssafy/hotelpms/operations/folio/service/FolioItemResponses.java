package com.ssafy.hotelpms.operations.folio.service;

import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.operations.folio.domain.FolioItem;
import com.ssafy.hotelpms.operations.folio.domain.FolioLedger;
import com.ssafy.hotelpms.operations.folio.dto.FolioItemResponse;

// 항목 응답 변환: 조회·입력 공용
final class FolioItemResponses {

    private static final String SYSTEM_NAME = "SYSTEM";

    private FolioItemResponses() {
    }

    static FolioItemResponse of(FolioItem item, FolioLedger ledger, String createdByName) {
        boolean payment = item.isPayment();
        return new FolioItemResponse(item.getId(), item.getItemType().name(), item.getCode().name(),
                item.getAmount(), item.getMethod() == null ? null : item.getMethod().name(), item.getStayDate(),
                item.getBusinessDate(), item.getRefItemId(), item.getDescription(), createdByName,
                item.getCreatedAt(), ledger.isAdjusted(item.getId()), ledger.isAdjustable(item),
                payment ? ledger.refundedAmount(item.getId()) : null,
                payment ? ledger.refundable(item) : null);
    }

    // 작성자 표시: 자동 처리는 SYSTEM
    static String displayName(AppUser user) {
        return user.getRole() == Role.SYSTEM ? SYSTEM_NAME : user.getName();
    }
}
