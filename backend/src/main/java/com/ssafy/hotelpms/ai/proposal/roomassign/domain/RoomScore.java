package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import java.util.List;

// ④ 점수: 예약 하나 × 후보 호실 하나. 층 몰림 감점은 배분 중에 바뀌어 여기 넣지 않음
public record RoomScore(RoomOption room, List<String> matched, Readiness readiness, int score) {

    public RoomScore {
        matched = List.copyOf(matched);
    }

    // 도착 일시(BR-16)까지 청소가 끝나는지
    public enum Readiness {
        READY,          // 지금 CLEAN·INSPECTED
        DONE_BY_ARRIVAL, // 배정된 청소 작업의 완료 예상이 도착 전
        UNKNOWN         // 청소 담당 미정이거나 도착 뒤에 끝남
    }
}
