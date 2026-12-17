package com.ssafy.hotelpms.operations.folio.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

// OP-16~19 응답: 넣은 항목 한 행 + 넣은 뒤 잔액
public record FolioItemResult(@JsonUnwrapped FolioItemResponse item, long balance) {
}
