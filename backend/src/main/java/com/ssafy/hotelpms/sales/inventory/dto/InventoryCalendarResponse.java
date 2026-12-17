package com.ssafy.hotelpms.sales.inventory.dto;

import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository.InventoryRow;
import com.ssafy.hotelpms.sales.rate.domain.RatePlan;
import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import com.ssafy.hotelpms.sales.roomtype.dto.RoomTypeResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public record InventoryCalendarResponse(
        LocalDate businessDate,
        RoomTypeSummary roomType,
        List<RatePlanSummary> ratePlans,
        OffsetDateTime lastAriSentAt,
        List<Day> days) {

    public record RoomTypeSummary(
            long id, String code, String nameKo, int roomCount, BigDecimal overbookRate, int overbookAllowance) {

        public static RoomTypeSummary of(RoomType type, int roomCount) {
            return new RoomTypeSummary(type.getId(), type.getCode(), type.getNameKo(), roomCount,
                    type.getOverbookRate(), RoomTypeResponse.overbookAllowance(roomCount, type.getOverbookRate()));
        }
    }

    public record RatePlanSummary(long id, String code, String nameKo, boolean onSale) {

        public static RatePlanSummary from(RatePlan plan) {
            return new RatePlanSummary(plan.getId(), plan.getCode(), plan.getNameKo(), plan.isOnSale());
        }
    }

    public record Day(
            LocalDate date,
            int roomCount,
            int outOfOrderCount,
            int actualRooms,
            int soldCount,
            int frontAvailable,
            int otaAvailable,
            boolean stopSell,
            int minStay,
            List<DayRate> rates,
            Long overbookingCaseId,
            Ari ari) {

        public static Day of(InventoryRow row, BigDecimal overbookRate, List<Long> ratePlanIds,
                Map<Long, Long> amounts, Long overbookingCaseId, Ari ari) {
            int actualRooms = row.roomCount() - row.outOfOrderCount();
            int allowance = RoomTypeResponse.overbookAllowance(row.roomCount(), overbookRate);
            int otaAvailable = row.stopSell() ? 0 : Math.max(0, actualRooms + allowance - row.soldCount());
            List<DayRate> rates = ratePlanIds.stream()
                    .map(id -> new DayRate(id, amounts.get(id)))
                    .toList();
            return new Day(row.date(), row.roomCount(), row.outOfOrderCount(), actualRooms, row.soldCount(),
                    actualRooms - row.soldCount(), otaAvailable, row.stopSell(), row.minStay(), rates,
                    overbookingCaseId, ari);
        }
    }

    public record DayRate(long ratePlanId, Long amount) {
    }

    public record Ari(String status, int attempts) {
    }
}
