package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import java.util.List;

// 층 몰림 감점은 배분 중에 바뀌어 여기 넣지 않음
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
        UNKNOWN         // 청소 담당 미정이거나 도착 뒤에 끝남
    }
}
