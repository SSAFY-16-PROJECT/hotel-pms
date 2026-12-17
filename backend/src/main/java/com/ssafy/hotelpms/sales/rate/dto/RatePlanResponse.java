package com.ssafy.hotelpms.sales.rate.dto;

import com.ssafy.hotelpms.sales.rate.domain.CancelPolicy;
import com.ssafy.hotelpms.sales.rate.domain.RatePlan;

public record RatePlanResponse(
        long id,
        String code,
        String nameKo,
        String nameEn,
        CancelPolicy cancelPolicy,
        Integer freeCancelDays,
        boolean onSale) {

    public static RatePlanResponse from(RatePlan plan) {
        Short freeCancelDays = plan.getFreeCancelDays();
        return new RatePlanResponse(
                plan.getId(),
                plan.getCode(),
                plan.getNameKo(),
                plan.getNameEn(),
                plan.getCancelPolicy(),
                freeCancelDays == null ? null : freeCancelDays.intValue(),
                plan.isOnSale());
    }
}
