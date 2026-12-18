package com.ssafy.hotelpms.operations.frontdesk.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.ssafy.hotelpms.operations.folio.dto.FolioBrief;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingProgress;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

// OP-05 응답
public record ReservationStayResponse(
        LocalDate businessDate,
        StayReservation reservation,
        StayRoom room,
        boolean fullyAssigned,
        List<AssignmentHistory> assignments,
        StayRecord stay,
        FolioBrief folio,
        boolean earlyCheckInNow,
        int lateCheckOutMinutes,
        boolean nightAuditRunning) {

    public record StayReservation(
            long reservationId,
            String reservationNo,
            String status,
            String source,
            String otaReservationNo,
            int version,
            long guestId,
            String guestName,
            String guestNameKo,
            String guestNameEn,
            String bookedGuestName,
            boolean nameCheckNeeded,
            String guestPhone,
            String roomTypeCode,
            String roomTypeName,
            String bookedRoomTypeCode,
            boolean upgraded,
            String ratePlanCode,
            String cancelPolicy,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            int nights,
            int adults,
            int children,
            @JsonFormat(pattern = "HH:mm") LocalTime eta,
            OffsetDateTime arrivalAt,
            String specialRequest) {
    }

    public record StayRoom(
            long roomId,
            String roomNo,
            String roomTypeCode,
            String hkStatus,
            boolean ready,
            boolean previousGuestStaying,
            OffsetDateTime lastCleanedAt,
            String lastCleanedBy,
            HousekeepingProgress housekeeping) {
    }

    public record AssignmentHistory(
            long assignmentId,
            String roomNo,
            String roomTypeCode,
            LocalDate startDate,
            LocalDate endDate,
            OffsetDateTime releasedAt,
            String assignedByName,
            OffsetDateTime assignedAt,
            Long aiProposalId) {
    }

    public record StayRecord(
            OffsetDateTime idCheckedAt,
            String idCheckedByName,
            OffsetDateTime checkedInAt,
            OffsetDateTime checkedOutAt,
            boolean earlyCheckIn,
            boolean earlyDeparture,
            Boolean penaltyWaived,
            String waiveReason) {
    }
}
