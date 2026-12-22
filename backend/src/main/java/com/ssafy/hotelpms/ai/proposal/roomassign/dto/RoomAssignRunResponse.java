package com.ssafy.hotelpms.ai.proposal.roomassign.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record RoomAssignRunResponse(
        UUID batchId,
        LocalDate targetBusinessDate,
        int createdCount,
        int upgradeCount,
        int expiredCount,
        List<Unassignable> unassignable,
        boolean preferenceParsed) {

    public record Unassignable(long reservationId, String reservationNo, String reason) {

        public static final String NO_ROOM = "NO_ROOM";
    }
}
