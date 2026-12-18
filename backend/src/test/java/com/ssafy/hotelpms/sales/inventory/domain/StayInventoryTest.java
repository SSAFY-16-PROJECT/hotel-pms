package com.ssafy.hotelpms.sales.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository.InventoryRow;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class StayInventoryTest {

    private static final LocalDate CHECK_IN = LocalDate.of(2026, 12, 10);

    @Test
    @DisplayName("남은 객실은 묵는 날 중 가장 적은 프론트 남은 수, 체크아웃 날은 보지 않는다")
    void available_isMinimumOfStayNights() {
        StayInventory stay = StayInventory.of(CHECK_IN, 2, List.of(
                row(10, 40, 1, 30, false, 1),
                row(11, 40, 0, 35, false, 1),
                row(12, 40, 0, 40, false, 1)), 2, 3).orElseThrow();

        assertThat(stay.available()).isEqualTo(5);
        assertThat(stay.bookable()).isTrue();
        assertThat(stay.reason()).isNull();
        assertThat(stay.label()).isNull();
    }

    @Test
    @DisplayName("최소 숙박은 도착일 값만 본다")
    void minStay_onlyCheckInDay() {
        StayInventory middle = StayInventory.of(CHECK_IN, 2, List.of(
                row(10, 40, 0, 0, false, 2),
                row(11, 40, 0, 0, false, 5)), 2, 3).orElseThrow();
        StayInventory arrival = StayInventory.of(CHECK_IN, 1, List.of(
                row(10, 40, 0, 0, false, 2)), 2, 3).orElseThrow();

        assertThat(middle.bookable()).isTrue();
        assertThat(arrival.reason()).isEqualTo(UnavailableReason.MIN_STAY);
        assertThat(arrival.label()).isEqualTo("최소 2박");
    }

    @Test
    @DisplayName("이유는 인원 초과 → 판매 중지 → 최소 숙박 → 판매 불가 순으로 먼저 걸린 것")
    void reason_order() {
        List<InventoryRow> rows = List.of(row(10, 40, 0, 40, true, 2));

        assertThat(StayInventory.of(CHECK_IN, 1, rows, 4, 3).orElseThrow().label()).isEqualTo("인원 초과");
        assertThat(StayInventory.of(CHECK_IN, 1, rows, 3, 3).orElseThrow().label()).isEqualTo("판매 중지");
        assertThat(StayInventory.of(CHECK_IN, 1, List.of(row(10, 40, 0, 40, false, 2)), 3, 3)
                .orElseThrow().label()).isEqualTo("최소 2박");
        assertThat(StayInventory.of(CHECK_IN, 1, List.of(row(10, 40, 0, 40, false, 1)), 3, 3)
                .orElseThrow().label()).isEqualTo("판매 불가");
    }

    @Test
    @DisplayName("고장으로 실제 객실이 판매보다 적으면 남은 객실이 음수이고 판매 불가")
    void outOfOrder_negativeAvailable() {
        StayInventory stay = StayInventory.of(CHECK_IN, 1, List.of(row(10, 40, 2, 39, false, 1)), 2, 3)
                .orElseThrow();

        assertThat(stay.available()).isEqualTo(-1);
        assertThat(stay.reason()).isEqualTo(UnavailableReason.SOLD_OUT);
    }

    @Test
    @DisplayName("묵는 날 중 재고 행이 없는 날이 있으면 결과 없음")
    void missingRow_empty() {
        assertThat(StayInventory.of(CHECK_IN, 2, List.of(row(10, 40, 0, 0, false, 1)), 2, 3)).isEmpty();
    }

    private static InventoryRow row(int day, int roomCount, int outOfOrder, int sold, boolean stopSell, int minStay) {
        return new InventoryRow(LocalDate.of(2026, 12, day), roomCount, outOfOrder, sold, stopSell, minStay);
    }
}
