package com.ssafy.hotelpms.operations.frontdesk.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

// OP-01 응답
public record FrontDeskSummaryResponse(
        LocalDate businessDate,
        Occupancy occupancy,
        TabCount arrivals,
        TabCount departures,
        int inHouse,
        int lateCheckOuts,
        int unassignedArrivals,
        int openOverbookings,
        int pendingRoomAssignProposals,
        List<OverbookingBand> overbookingBands,
        boolean businessDateBehind,
        boolean nightAuditRunning) {

    public record Occupancy(int occupiedRooms, int availableRooms, BigDecimal rate) {
    }

    // total: 탭 행 수, remaining: 아직 처리 전(도착은 CONFIRMED, 출발은 IN_HOUSE)
    public record TabCount(int total, int remaining) {
    }

    public record OverbookingBand(
            long caseId,
            LocalDate stayDate,
            String roomTypeCode,
            int overCount,
            int soldRooms,
            int actualRooms,
            List<UnassignedGuest> unassignedGuests) {
    }

    public record UnassignedGuest(long reservationId, String guestName) {
    }
}
