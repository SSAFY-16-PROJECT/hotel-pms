package com.ssafy.hotelpms.operations.frontdesk.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingProgress;
import java.time.LocalTime;
import java.time.OffsetDateTime;

// OP-02 행
public record ArrivalItem(
        long reservationId,
        String reservationNo,
        String status,
        String source,
        String otaReservationNo,
        @JsonFormat(pattern = "HH:mm") LocalTime eta,
        OffsetDateTime arrivalAt,
        long guestId,
        String guestName,
        String bookedGuestName,
        boolean nameCheckNeeded,
        String guestPhone,
        int adults,
        int children,
        int visitCount,
        String roomTypeCode,
        String bookedRoomTypeCode,
        String specialRequest,
        ArrivalRoom room,
        SuggestedRoom suggestedRoom,
        boolean overbookingAffected,
        Long overbookingCaseId,
        OffsetDateTime checkedInAt,
        Boolean earlyCheckIn) {

    public record ArrivalRoom(
            long roomId,
            String roomNo,
            String hkStatus,
            boolean ready,
            boolean previousGuestStaying,
            HousekeepingProgress housekeeping) {
    }

    public record SuggestedRoom(long roomId, String roomNo) {
    }
}
