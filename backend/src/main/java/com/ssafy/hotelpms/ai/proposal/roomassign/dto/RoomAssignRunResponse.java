package com.ssafy.hotelpms.ai.proposal.roomassign.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// AP-01 응답
public record RoomAssignRunResponse(
        UUID batchId,
        LocalDate targetBusinessDate,
        int createdCount,
        int upgradeCount,
        int expiredCount,
        List<Unassignable> unassignable,
        boolean preferenceParsed) {

    // 후보가 없어 제안하지 못한 예약(UC-21 4e)
    public record Unassignable(long reservationId, String reservationNo, String reason) {

        public static final String NO_ROOM = "NO_ROOM";
    }
}
