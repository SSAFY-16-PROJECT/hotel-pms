package com.ssafy.hotelpms.operations.assignment.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.ssafy.hotelpms.operations.assignment.domain.CandidateMode;
import com.ssafy.hotelpms.operations.assignment.domain.UnavailableReason;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingProgress;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

// OP-06 응답
public record RoomCandidatesResponse(
        CandidateMode mode,
        LocalDate fromDate,
        LocalDate toDate,
        CandidateReservation reservation,
        SameTypeGroup sameType,
        List<UpperTypeGroup> upperTypes,
        int sameTypeCount,
        int upperTypeCount) {

    public record CandidateReservation(
            long reservationId,
            String reservationNo,
            String guestName,
            String roomTypeCode,
            String bookedRoomTypeCode,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            int nights,
            @JsonFormat(pattern = "HH:mm") LocalTime eta,
            OffsetDateTime arrivalAt,
            int adults,
            int children,
            String specialRequest,
            Long currentRoomId,
            String currentRoomNo,
            int version) {
    }

    public record SameTypeGroup(
            long roomTypeId,
            String roomTypeCode,
            String roomTypeName,
            List<CandidateRoom> rooms,
            List<UnavailableRoom> unavailable) {
    }

    public record UpperTypeGroup(
            long roomTypeId,
            String roomTypeCode,
            String roomTypeName,
            int maxOccupancy,
            int remaining,
            List<CandidateRoom> rooms,
            List<UnavailableRoom> unavailable) {
    }

    public record CandidateRoom(
            long roomId,
            String roomNo,
            int floor,
            String hkStatus,
            boolean ready,
            List<String> features,
            HousekeepingProgress housekeeping,
            boolean proposedForThis,
            List<ProposalRef> proposedForOthers) {
    }

    public record ProposalRef(long proposalId, long reservationId, String guestName) {
    }

    public record UnavailableRoom(
            long roomId,
            String roomNo,
            UnavailableReason reason,
            String reservationNo,
            String guestName,
            LocalDate outOfOrderEndDate,
            String hkStatus) {
    }
}
