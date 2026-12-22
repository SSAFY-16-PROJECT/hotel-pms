package com.ssafy.hotelpms.operations.folio.dto;

import com.ssafy.hotelpms.operations.folio.domain.FolioItemCode;
import com.ssafy.hotelpms.operations.folio.domain.FolioItemType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

// OP-16 요청: itemType INCIDENTAL·ADJUSTMENT, code는 INCIDENTAL만, description은 ADJUSTMENT면 필수
public record AddFolioItemRequest(
        @NotNull(message = "종류를 선택하십시오") FolioItemType itemType,
        FolioItemCode code,
        @NotNull(message = "금액을 입력하십시오")
        @Positive(message = "0원보다 큰 금액을 입력하십시오")
        @Max(value = 100_000_000, message = "1억 원 이하로 입력하십시오") Long amount,
        @Size(max = 200, message = "내용은 200자 이내로 입력하십시오") String description) {
}
