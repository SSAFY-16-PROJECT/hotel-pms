package com.ssafy.hotelpms.sales.rate.dto;

import java.time.LocalDate;
import java.util.List;

public record RateBulkPreviewResponse(List<Row> rows, int count, List<LocalDate> skippedPastDates) {

    public record Row(LocalDate date, long ratePlanId, String ratePlanName, long currentAmount, long newAmount) {
    }
}
