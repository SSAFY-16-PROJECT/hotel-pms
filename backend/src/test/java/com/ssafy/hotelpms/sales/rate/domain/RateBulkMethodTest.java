package com.ssafy.hotelpms.sales.rate.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RateBulkMethodTest {

    @Test
    @DisplayName("금액 지정은 그 금액, 원 올림·내림은 현재 + 금액")
    void setAndAmount() {
        assertThat(RateBulkMethod.SET.apply(119_000, 150_000L, null)).isEqualTo(150_000);
        assertThat(RateBulkMethod.AMOUNT.apply(119_000, 5_500L, null)).isEqualTo(124_500);
        assertThat(RateBulkMethod.AMOUNT.apply(119_000, -9_000L, null)).isEqualTo(110_000);
    }

    @ParameterizedTest(name = "{0} × (1 + {1}) → {2}")
    @CsvSource({
            "119000, 0.10, 131000",
            "107000, 0.10, 118000",
            "100000, 0.005, 101000",
            "100000, 0.0049, 100000",
            "107000, -0.05, 102000",
            "1000, -0.9996, 0"
    })
    @DisplayName("% 변경은 천 원 단위 반올림(HALF_UP)")
    void percent_roundsToThousandHalfUp(long current, String rate, long expected) {
        assertThat(RateBulkMethod.PERCENT.apply(current, null, new BigDecimal(rate))).isEqualTo(expected);
    }
}
