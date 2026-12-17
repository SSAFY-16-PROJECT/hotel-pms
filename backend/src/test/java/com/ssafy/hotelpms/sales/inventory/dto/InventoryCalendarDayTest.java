package com.ssafy.hotelpms.sales.inventory.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.sales.inventory.dto.InventoryCalendarResponse.Day;
import com.ssafy.hotelpms.sales.inventory.dto.InventoryCalendarResponse.DayRate;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository.InventoryRow;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class InventoryCalendarDayTest {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 4);
    private static final BigDecimal RATE = new BigDecimal("0.050");

    @ParameterizedTest(name = "호실 {0}, 고장 {1}, 판매 {2}, 중지 {3} → 실제 {4}, 프론트 {5}, OTA {6}")
    @CsvSource({
            "40, 0, 31, false, 40, 9, 11",
            "40, 1, 40, false, 39, -1, 1",
            "40, 0, 45, false, 40, -5, 0",
            "40, 0, 10, true, 40, 30, 0",
            "4, 0, 4, false, 4, 0, 0",
            "0, 0, 0, false, 0, 0, 0"
    })
    @DisplayName("남은 수: 실제 = 호실 − 고장, 프론트 = 실제 − 판매, OTA = max(0, 실제 + 내림(호실 × 허용률) − 판매), 중지면 0")
    void counts(int roomCount, int outOfOrder, int sold, boolean stopSell, int actual, int front, int ota) {
        Day day = Day.of(new InventoryRow(DATE, roomCount, outOfOrder, sold, stopSell, 1), RATE,
                List.of(), Map.of(), null, null);

        assertThat(day.actualRooms()).isEqualTo(actual);
        assertThat(day.frontAvailable()).isEqualTo(front);
        assertThat(day.otaAvailable()).isEqualTo(ota);
    }

    @Test
    @DisplayName("요금: 요금제 순서대로, 요금 행이 없으면 null")
    void rates_inPlanOrder_missingIsNull() {
        Day day = Day.of(new InventoryRow(DATE, 40, 0, 0, false, 2), RATE,
                List.of(2L, 1L), Map.of(1L, 119_000L), 7L, null);

        assertThat(day.rates()).containsExactly(new DayRate(2L, null), new DayRate(1L, 119_000L));
        assertThat(day.minStay()).isEqualTo(2);
        assertThat(day.overbookingCaseId()).isEqualTo(7L);
    }
}
