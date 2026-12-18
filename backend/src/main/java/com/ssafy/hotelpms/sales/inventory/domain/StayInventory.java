package com.ssafy.hotelpms.sales.inventory.domain;

import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository.InventoryRow;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public record StayInventory(int available, int minStay, UnavailableReason reason) {

    public static Optional<StayInventory> of(LocalDate checkInDate, int nights, List<InventoryRow> rows,
            int guests, int maxOccupancy) {
        LocalDate checkOutDate = checkInDate.plusDays(nights);
        List<InventoryRow> stayRows = rows.stream()
                .filter(row -> !row.date().isBefore(checkInDate) && row.date().isBefore(checkOutDate))
                .toList();
        if (stayRows.size() < nights) {
            return Optional.empty();
        }
        int available = stayRows.stream().mapToInt(InventoryRow::frontAvailable).min().orElseThrow();
        int minStay = stayRows.stream()
                .filter(row -> row.date().equals(checkInDate))
                .findFirst()
                .orElseThrow()
                .minStay();
        return Optional.of(new StayInventory(available, minStay,
                reason(guests, maxOccupancy, stayRows, nights, minStay, available)));
    }

    public boolean bookable() {
        return reason == null;
    }

    public String label() {
        return reason == null ? null : reason.label(minStay);
    }

    private static UnavailableReason reason(int guests, int maxOccupancy, List<InventoryRow> rows, int nights,
            int minStay, int available) {
        if (guests > maxOccupancy) {
            return UnavailableReason.OCCUPANCY_EXCEEDED;
        }
        if (rows.stream().anyMatch(InventoryRow::stopSell)) {
            return UnavailableReason.STOP_SELL;
        }
        if (nights < minStay) {
            return UnavailableReason.MIN_STAY;
        }
        if (available <= 0) {
            return UnavailableReason.SOLD_OUT;
        }
        return null;
    }
}
