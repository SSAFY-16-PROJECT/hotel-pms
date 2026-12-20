package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomScore.Readiness;
import java.time.OffsetDateTime;
import java.util.List;

// ④ 점수 계산(FR-AI1-04). 코드가 매기고 LLM은 관여하지 않음(BR-13)
public final class RoomScorer {

    // 선호 하나 맞을 때
    public static final int PER_MATCHED_TAG = 30;
    // 도착 전에 들어갈 수 있는 방
    public static final int READY = 20;
    public static final int DONE_BY_ARRIVAL = 10;
    // 재방문 게스트 우대: 모든 후보에 더해 배분 때 먼저 고르게 함
    public static final int REVISIT = 10;
    // 상위 타입은 순위 차이만큼 덜 선호(같은 순위 안에서는 가까운 타입부터)
    public static final int PER_UPGRADE_RANK = 5;
    // 한 층에 몰림 방지: 같은 실행에서 그 층에 이미 준 방 하나마다(배분이 씀)
    public static final int PER_SAME_FLOOR = 8;

    private RoomScorer() {
    }

    public static RoomScore score(ArrivalRequest arrival, Preference preference, RoomOption room) {
        List<String> matched = preference.matchedBy(room.features());
        Readiness readiness = readiness(room, arrival.arrivalAt());
        int score = matched.size() * PER_MATCHED_TAG
                + switch (readiness) {
                    case READY -> READY;
                    case DONE_BY_ARRIVAL -> DONE_BY_ARRIVAL;
                    case UNKNOWN -> 0;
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
