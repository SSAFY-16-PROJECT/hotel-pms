package com.ssafy.hotelpms.operations.frontdesk.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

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
