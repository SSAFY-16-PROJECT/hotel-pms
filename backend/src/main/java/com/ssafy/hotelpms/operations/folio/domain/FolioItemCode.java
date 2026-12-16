package com.ssafy.hotelpms.operations.folio.domain;

import lombok.Getter;

// 항목 코드표(FR-B7-02, D-26): 종류 짝은 DB folio_item_pairs CHECK와 동일
@Getter
public enum FolioItemCode {
    ROOM(FolioItemType.ROOM_CHARGE),
    EARLY_CHECKIN(FolioItemType.INCIDENTAL),
    MINIBAR(FolioItemType.INCIDENTAL),
    RESTAURANT(FolioItemType.INCIDENTAL),
    LAUNDRY(FolioItemType.INCIDENTAL),
    OTHER(FolioItemType.INCIDENTAL),
    CANCEL_FEE(FolioItemType.FEE),
    NO_SHOW_FEE(FolioItemType.FEE),
    EARLY_DEPARTURE_FEE(FolioItemType.FEE),
    PREPAID(FolioItemType.PAYMENT),
    PAYMENT(FolioItemType.PAYMENT),
    REFUND(FolioItemType.REFUND),
    ADJUSTMENT(FolioItemType.ADJUSTMENT);

    private final FolioItemType itemType;

    FolioItemCode(FolioItemType itemType) {
        this.itemType = itemType;
    }
}
