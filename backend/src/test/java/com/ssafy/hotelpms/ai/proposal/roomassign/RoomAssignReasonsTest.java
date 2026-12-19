package com.ssafy.hotelpms.ai.proposal.roomassign;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.Preference;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Allocation;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAssignReasons;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomOption;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomScorer;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RoomAssignReasonsTest {

    private static final OffsetDateTime ARRIVAL = OffsetDateTime.parse("2026-12-04T15:00:00+09:00");

    @DisplayName("맞은 선호를 요청으로 적고 층·호실·청소 상태를 붙인다(FR-AI1-06 예시)")
    @Test
    void matchedPreference() {
        Preference quiet = Preference.parsed(List.of("HIGH_FLOOR", "FAR_ELEVATOR", "AWAY_FROM_ROAD"));
        RoomOption room = new RoomOption(908, "908", 9, "STD", List.of("HIGH_FLOOR", "FAR_ELEVATOR"), true, null,
                null, 0);

        assertThat(reason(arrival(false), quiet, room))
                .isEqualTo("고층·엘리베이터 원거리 요청 → 9층 908호, 청소 완료");
    }

    @DisplayName("선호가 있는데 맞는 방이 없으면 그렇게 적는다")
    @Test
    void unmatchedPreference() {
        Preference bath = Preference.parsed(List.of("BATHTUB"));
        RoomOption room = new RoomOption(305, "305", 3, "STD", List.of(), false, ARRIVAL.minusHours(1), null, 0);

        assertThat(reason(arrival(false), bath, room))
                .isEqualTo("욕조 요청, 맞는 빈 방 없음 → 3층 305호, 도착 전 청소 완료 예정");
    }

    @DisplayName("업그레이드와 재방문 우대를 적는다")
    @Test
    void upgradeAndRevisit() {
        RoomOption upgrade = new RoomOption(402, "402", 4, "SUP", List.of(), false, null, 2L, 1);

        assertThat(reason(arrival(true), Preference.none(), upgrade))
                .isEqualTo("같은 타입 빈 방 없음 → SUP 무상 업그레이드 4층 402호, 청소 확인 필요, 재방문 우대");
    }

    @DisplayName("해석에 실패하면 앞에 '선호 해석 실패, 조건만 반영'을 붙인다(UC-21 3e)")
    @Test
    void parseFailed() {
        RoomOption room = new RoomOption(701, "701", 7, "STD", List.of(), true, null, null, 0);

        assertThat(reason(arrival(false), Preference.failed(), room))
                .isEqualTo("선호 해석 실패, 조건만 반영. 선호 없음 → 7층 701호, 청소 완료");
    }

    private static String reason(ArrivalRequest arrival, Preference preference, RoomOption room) {
        return RoomAssignReasons.of(new Allocation(arrival, preference, RoomScorer.score(arrival, preference, room),
                List.of()));
    }

    private static ArrivalRequest arrival(boolean revisit) {
        return new ArrivalRequest(1, "R261204-0001", 1, 1, 1, ARRIVAL.toLocalDate(),
                ARRIVAL.toLocalDate().plusDays(1), 2, null, ARRIVAL, "요청", null, revisit, 0);
    }
}
