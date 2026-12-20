package com.ssafy.hotelpms.operations.folio.dto;

// 프론트 목록의 폴리오 금액: 원장 잔액(BR-06), 받을 금액(OP-15 amountDue와 같은 계산)
public record FolioBalance(long folioId, long balance, long amountDue) {
}
