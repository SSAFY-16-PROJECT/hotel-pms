package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import java.util.List;

public record RoomScore(RoomOption room, List<String> matched, Readiness readiness, int score) {

    public RoomScore {
        matched = List.copyOf(matched);
    }

    public RoomScore asGuestStaying() {
        return new RoomScore(room, matched, Readiness.GUEST_STAYING, score - RoomScorer.GUEST_STAYING_PENALTY);
    }

    public enum Readiness {
        GUEST_STAYING,
        READY,
        DONE_BY_ARRIVAL,
        UNKNOWN
    }
}
