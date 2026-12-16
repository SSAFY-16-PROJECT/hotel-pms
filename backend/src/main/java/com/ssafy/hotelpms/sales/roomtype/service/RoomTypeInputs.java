package com.ssafy.hotelpms.sales.roomtype.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.sales.roomtype.dto.CreateRoomTypeRequest.BaseRate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class RoomTypeInputs {

    private static final int OVERBOOK_RATE_SCALE = 3;

    private RoomTypeInputs() {
    }

    static BigDecimal overbookRate(BigDecimal value) {
        return value.setScale(OVERBOOK_RATE_SCALE, RoundingMode.UNNECESSARY);
    }

    static void checkOccupancy(int baseOccupancy, int maxOccupancy) {
        if (maxOccupancy < baseOccupancy) {
            throw invalidField("maxOccupancy", "최대 인원은 기준 인원보다 작을 수 없습니다");
        }
    }

    static Map<Long, Long> baseRateAmounts(List<BaseRate> baseRates, Collection<Long> ratePlanIds) {
        Map<Long, Long> amounts = new TreeMap<>();
        for (BaseRate baseRate : baseRates) {
            if (baseRate == null || baseRate.ratePlanId() == null || baseRate.amount() == null
                    || baseRate.amount() <= 0 || amounts.put(baseRate.ratePlanId(), baseRate.amount()) != null) {
                throw invalidBaseRates();
            }
        }
        if (!amounts.keySet().equals(Set.copyOf(ratePlanIds))) {
            throw invalidBaseRates();
        }
        return amounts;
    }

    static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }

    static CustomException invalidField(String field, String message) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return new CustomException(errorCode, errorCode.getMessage(), List.of(new FieldErrorResponse(field, message)));
    }

    private static CustomException invalidBaseRates() {
        return invalidField("baseRates", "요금제마다 0보다 큰 기본 요금을 하나씩 입력하십시오");
    }
}
