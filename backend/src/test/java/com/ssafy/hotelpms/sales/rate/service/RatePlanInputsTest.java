package com.ssafy.hotelpms.sales.rate.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.sales.rate.domain.CancelPolicy;
import com.ssafy.hotelpms.sales.rate.dto.CreateRatePlanRequest.BaseRate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RatePlanInputsTest {

    private static final List<Long> ROOM_TYPE_IDS = List.of(1L, 2L);

    @Test
    @DisplayName("취소 기한: 무료 취소는 값이 있어야 하고 0도 됨, 환불 불가는 비어 있어야 함")
    void freeCancelDays() {
        assertThat(RatePlanInputs.freeCancelDays(CancelPolicy.FREE_CANCEL, 3)).isEqualTo((short) 3);
        assertThat(RatePlanInputs.freeCancelDays(CancelPolicy.FREE_CANCEL, 0)).isEqualTo((short) 0);
        assertThat(RatePlanInputs.freeCancelDays(CancelPolicy.NON_REFUNDABLE, null)).isNull();
        expectFieldError(() -> RatePlanInputs.freeCancelDays(CancelPolicy.FREE_CANCEL, null),
                "freeCancelDays", "무료 취소 기한을 입력하십시오");
        expectFieldError(() -> RatePlanInputs.freeCancelDays(CancelPolicy.NON_REFUNDABLE, 3),
                "freeCancelDays", "환불 불가 요금제는 무료 취소 기한을 비워 두십시오");
    }

    @Test
    @DisplayName("기본 요금: 타입마다 하나씩이면 타입 id 순 금액")
    void baseRateAmounts_allTypes_returnsAmountsById() {
        Map<Long, Long> amounts = RatePlanInputs.baseRateAmounts(
                List.of(new BaseRate(2L, 150_000L), new BaseRate(1L, 120_000L)), ROOM_TYPE_IDS);

        assertThat(amounts).containsExactly(Map.entry(1L, 120_000L), Map.entry(2L, 150_000L));
    }

    @Test
    @DisplayName("기본 요금: 빠짐, 중복, 없는 타입, 0 이하, 빈 값은 baseRates 오류")
    void baseRateAmounts_invalid_throwsBaseRatesError() {
        expectBaseRatesError(new BaseRate(1L, 120_000L));
        expectBaseRatesError(new BaseRate(1L, 120_000L), new BaseRate(1L, 100_000L), new BaseRate(2L, 150_000L));
        expectBaseRatesError(new BaseRate(1L, 120_000L), new BaseRate(2L, 150_000L), new BaseRate(3L, 90_000L));
        expectBaseRatesError(new BaseRate(1L, 120_000L), new BaseRate(2L, 0L));
        expectBaseRatesError(new BaseRate(1L, 120_000L), new BaseRate(null, 150_000L));
        expectBaseRatesError(new BaseRate(1L, 120_000L), new BaseRate(2L, null));
        expectBaseRatesError(new BaseRate(1L, 120_000L), null);
    }

    private void expectBaseRatesError(BaseRate... baseRates) {
        expectFieldError(() -> RatePlanInputs.baseRateAmounts(Arrays.asList(baseRates), ROOM_TYPE_IDS),
                "baseRates", "객실 타입마다 0보다 큰 기본 요금을 하나씩 입력하십시오");
    }

    private void expectFieldError(ThrowingCallable call, String field, String message) {
        assertThatThrownBy(call)
                .isInstanceOf(CustomException.class)
                .extracting(e -> ((CustomException) e).getDetail())
                .isEqualTo(List.of(new FieldErrorResponse(field, message)));
    }
}
