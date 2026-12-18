package com.ssafy.hotelpms.sales.inventory.dto;

import com.ssafy.hotelpms.sales.inventory.domain.StayInventory;
import com.ssafy.hotelpms.sales.inventory.domain.UnavailableReason;
import com.ssafy.hotelpms.sales.rate.domain.CancelPolicy;
import com.ssafy.hotelpms.sales.rate.domain.RatePlan;
import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

public record AvailabilityResponse(LocalDate checkInDate, LocalDate checkOutDate, int nights, List<Result> results) {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalTime FREE_CANCEL_END = LocalTime.of(23, 59);

    public record Result(
            long roomTypeId,
            String roomTypeCode,
            String roomTypeName,
            int maxOccupancy,
            long ratePlanId,
            String ratePlanCode,
            String ratePlanName,
            CancelPolicy cancelPolicy,
            Integer freeCancelDays,
            OffsetDateTime freeCancelDeadline,
            int available,
            boolean bookable,
            UnavailableReason unavailableReason,
            String unavailableLabel,
            List<NightlyRate> nightlyRates,
            long totalAmount,
            long firstNightAmount) {

        public static Result of(RoomType type, RatePlan plan, LocalDate checkInDate, StayInventory inventory,
                List<NightlyRate> nightlyRates) {
            Integer freeCancelDays = plan.getFreeCancelDays() == null ? null : plan.getFreeCancelDays().intValue();
            OffsetDateTime deadline = freeCancelDays == null
                    ? null
                    : checkInDate.minusDays(freeCancelDays).atTime(FREE_CANCEL_END).atZone(SEOUL).toOffsetDateTime();
            return new Result(type.getId(), type.getCode(), type.getNameKo(), type.getMaxOccupancy(),
                    plan.getId(), plan.getCode(), plan.getNameKo(), plan.getCancelPolicy(), freeCancelDays,
                    deadline, inventory.available(), inventory.bookable(), inventory.reason(), inventory.label(),
                    nightlyRates,
                    nightlyRates.stream().mapToLong(NightlyRate::amount).sum(),
                    nightlyRates.getFirst().amount());
        }
    }

    public record NightlyRate(LocalDate stayDate, long amount) {
    }
}
