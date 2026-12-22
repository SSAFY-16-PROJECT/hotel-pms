package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomScore.Readiness;
import java.time.OffsetDateTime;
import java.util.List;

public final class RoomScorer {

    public static final int PER_MATCHED_TAG = 30;
    public static final int READY = 20;
    public static final int DONE_BY_ARRIVAL = 10;
    public static final int REVISIT = 10;
    public static final int PER_UPGRADE_RANK = 5;
    public static final int PER_SAME_FLOOR = 8;
    public static final int GUEST_STAYING_PENALTY = 10_000;

    private RoomScorer() {
    }

    public static RoomScore score(ArrivalRequest arrival, Preference preference, RoomOption room) {
        List<String> matched = preference.matchedBy(room.features());
        Readiness readiness = readiness(room, arrival.arrivalAt());
        int score = matched.size() * PER_MATCHED_TAG
                + switch (readiness) {
                    case READY -> READY;
                    case DONE_BY_ARRIVAL -> DONE_BY_ARRIVAL;
                    case UNKNOWN, GUEST_STAYING -> 0;
                }
                + (arrival.revisit() ? REVISIT : 0)
                - room.rankGap() * PER_UPGRADE_RANK;
        return new RoomScore(room, matched, readiness, score);
    }

    private static Readiness readiness(RoomOption room, OffsetDateTime arrivalAt) {
        if (room.ready()) {
            return Readiness.READY;
        }
        OffsetDateTime doneAt = room.expectedDoneAt();
        if (doneAt != null && arrivalAt != null && !doneAt.isAfter(arrivalAt)) {
            return Readiness.DONE_BY_ARRIVAL;
        }
        return Readiness.UNKNOWN;
    }
}
