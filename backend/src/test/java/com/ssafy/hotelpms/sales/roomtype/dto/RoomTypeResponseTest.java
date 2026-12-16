package com.ssafy.hotelpms.sales.roomtype.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RoomTypeResponseTest {

    @ParameterizedTest(name = "{0}실 × {1} → {2}")
    @CsvSource({
            "40, 0.050, 2",
            "39, 0.050, 1",
            "20, 0.050, 1",
            "19, 0.050, 0",
            "12, 0.125, 1",
            "4, 0.000, 0",
            "0, 0.050, 0"
    })
    void overbookAllowance_isRoundedDown(int roomCount, String overbookRate, int expected) {
        assertThat(RoomTypeResponse.overbookAllowance(roomCount, new BigDecimal(overbookRate))).isEqualTo(expected);
    }
}
