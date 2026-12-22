package com.ssafy.hotelpms.operations.nightaudit.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

public record NightAuditStatusResponse(
        LocalDate businessDate,
        LocalDate nextBusinessDate,
        OffsetDateTime now,
        @JsonFormat(pattern = "HH:mm") LocalTime nightAuditTime,
        boolean businessDateBehind,
        boolean closingEarly,
        boolean running,
        Run run,
        List<Departure> departures,
        List<Arrival> arrivals,
        List<Cleaning> cleanings,
        List<MissingRate> missingRates,
        Passed passed,
        List<ResolvedOverbooking> resolvedOverbookings,
        Plan plan,
        boolean canRun,
        BlockReason blockReason) {

    public enum BlockReason {
        BUSINESS_DATE_AHEAD,
        DEPARTURES_REMAIN,
        CLEANING_IN_PROGRESS,
        ROOM_RATE_MISSING,
        RUNNING,
        ALREADY_DONE
    }

    public record Run(long id, NightAuditStatus status, int attemptCount, String lastError) {
    }

    public record Departure(long reservationId, String reservationNo, String guestName, String roomNo,
            long balance) {
    }

    public record Arrival(
            long reservationId,
            String reservationNo,
            String guestName,
            String roomTypeCode,
            String roomNo,
            @JsonFormat(pattern = "HH:mm") LocalTime eta,
            OffsetDateTime arrivalAt,
            long noShowPenalty,
            long noShowRefund) {
    }

    public record Cleaning(long taskId, String roomNo, String assigneeName) {
    }

    public record MissingRate(long reservationId, String reservationNo, String guestName, String roomNo) {
    }

    public record Passed(int unassignedArrivals, int missingRoomCharges) {
    }

    public record ResolvedOverbooking(long caseId, String roomTypeCode, LocalDate stayDate, int overCount) {
    }

    public record Plan(
            int noShowCount,
            long noShowPenaltyTotal,
            int roomChargeCount,
            int stayoverTaskCount,
            int overbookingExpireCount,
            int proposalExpireCount,
            BigDecimal expectedOccupancy) {
    }
}
