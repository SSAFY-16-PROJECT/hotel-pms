package com.ssafy.hotelpms.sales.inventory.dto;

import java.time.LocalDate;
import java.util.List;

public record InventoryUpdateResponse(int updatedDates, List<LocalDate> skippedPastDates) {
}
