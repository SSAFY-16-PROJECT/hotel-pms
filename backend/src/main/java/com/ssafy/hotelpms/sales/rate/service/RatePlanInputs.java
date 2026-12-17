package com.ssafy.hotelpms.sales.rate.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.sales.rate.domain.CancelPolicy;
import com.ssafy.hotelpms.sales.rate.dto.CreateRatePlanRequest.BaseRate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class RatePlanInputs {

    private RatePlanInputs() {
    }

    static Short freeCancelDays(CancelPolicy cancelPolicy, Integer freeCancelDays) {
        if (cancelPolicy == CancelPolicy.FREE_CANCEL && freeCancelDays == null) {
            throw invalidField("freeCancelDays", "무료 취소 기한을 입력하십시오");
        }
        if (cancelPolicy == CancelPolicy.NON_REFUNDABLE && freeCancelDays != null) {
            throw invalidField("freeCancelDays", "환불 불가 요금제는 무료 취소 기한을 비워 두십시오");
        }
        return freeCancelDays == null ? null : freeCancelDays.shortValue();
    }

    static Map<Long, Long> baseRateAmounts(List<BaseRate> baseRates, Collection<Long> roomTypeIds) {
        Map<Long, Long> amounts = new TreeMap<>();
        for (BaseRate baseRate : baseRates) {
            if (baseRate == null || baseRate.roomTypeId() == null || baseRate.amount() == null
                    || baseRate.amount() <= 0 || amounts.put(baseRate.roomTypeId(), baseRate.amount()) != null) {
                throw invalidBaseRates();
            }
        }
        if (!amounts.keySet().equals(Set.copyOf(roomTypeIds))) {
            throw invalidBaseRates();
        }
        return amounts;
    }

    private static CustomException invalidBaseRates() {
        return invalidField("baseRates", "객실 타입마다 0보다 큰 기본 요금을 하나씩 입력하십시오");
    }

    private static CustomException invalidField(String field, String message) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return new CustomException(errorCode, errorCode.getMessage(), List.of(new FieldErrorResponse(field, message)));
    }
}
