package com.ssafy.hotelpms.sales.rate.dto;

import java.time.LocalDate;
import java.util.List;

public record RateBulkResponse(int updatedCount, List<LocalDate> skippedPastDates) {
}
