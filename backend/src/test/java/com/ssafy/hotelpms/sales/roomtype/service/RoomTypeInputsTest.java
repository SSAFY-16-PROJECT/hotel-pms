package com.ssafy.hotelpms.sales.roomtype.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.sales.roomtype.dto.CreateRoomTypeRequest.BaseRate;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RoomTypeInputsTest {

    private static final List<Long> RATE_PLAN_IDS = List.of(1L, 2L);

    @Test
    @DisplayName("인원: 최대가 기준보다 작으면 maxOccupancy 오류, 같으면 통과")
    void checkOccupancy() {
        expectFieldError(() -> RoomTypeInputs.checkOccupancy(3, 2),
                "maxOccupancy", "최대 인원은 기준 인원보다 작을 수 없습니다");
        assertThatCode(() -> RoomTypeInputs.checkOccupancy(2, 2)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("기본 요금: 요금제마다 하나씩이면 요금제 id 순 금액")
    void baseRateAmounts_allPlans_returnsAmountsById() {
        Map<Long, Long> amounts = RoomTypeInputs.baseRateAmounts(
                List.of(new BaseRate(2L, 108_000L), new BaseRate(1L, 120_000L)), RATE_PLAN_IDS);

        assertThat(amounts).containsExactly(Map.entry(1L, 120_000L), Map.entry(2L, 108_000L));
    }

    @Test
    @DisplayName("기본 요금: 빠짐, 중복, 없는 요금제, 0 이하, 빈 값은 baseRates 오류")
    void baseRateAmounts_invalid_throwsBaseRatesError() {
        expectBaseRatesError(new BaseRate(1L, 120_000L));
        expectBaseRatesError(new BaseRate(1L, 120_000L), new BaseRate(1L, 100_000L), new BaseRate(2L, 108_000L));
        expectBaseRatesError(new BaseRate(1L, 120_000L), new BaseRate(2L, 108_000L), new BaseRate(3L, 90_000L));
        expectBaseRatesError(new BaseRate(1L, 120_000L), new BaseRate(2L, 0L));
        expectBaseRatesError(new BaseRate(1L, 120_000L), new BaseRate(2L, -1L));
        expectBaseRatesError(new BaseRate(1L, 120_000L), new BaseRate(null, 108_000L));
        expectBaseRatesError(new BaseRate(1L, 120_000L), new BaseRate(2L, null));
        expectBaseRatesError(new BaseRate(1L, 120_000L), null);
    }

    @Test
    @DisplayName("허용률: 소수 셋째 자리로 맞춰 같은 값이면 equals도 같음")
    void overbookRate_normalizesScale() {
        assertThat(RoomTypeInputs.overbookRate(new BigDecimal("0.05"))).isEqualTo(new BigDecimal("0.050"));
        assertThat(RoomTypeInputs.overbookRate(new BigDecimal("0"))).isEqualTo(new BigDecimal("0.000"));
        assertThat(RoomTypeInputs.overbookRate(new BigDecimal("0.125"))).isEqualTo(new BigDecimal("0.125"));
    }

    @Test
    @DisplayName("설명: 빈 값은 null, 앞뒤 공백 제거")
    void blankToNull() {
        assertThat(RoomTypeInputs.blankToNull(null)).isNull();
        assertThat(RoomTypeInputs.blankToNull("   ")).isNull();
        assertThat(RoomTypeInputs.blankToNull(" 퀸 침대 1 ")).isEqualTo("퀸 침대 1");
    }

    private void expectBaseRatesError(BaseRate... baseRates) {
        expectFieldError(() -> RoomTypeInputs.baseRateAmounts(Arrays.asList(baseRates), RATE_PLAN_IDS),
                "baseRates", "요금제마다 0보다 큰 기본 요금을 하나씩 입력하십시오");
    }

    private void expectFieldError(ThrowingCallable call, String field, String message) {
        assertThatThrownBy(call)
                .isInstanceOf(CustomException.class)
                .extracting(e -> ((CustomException) e).getDetail())
                .isEqualTo(List.of(new FieldErrorResponse(field, message)));
    }
}
