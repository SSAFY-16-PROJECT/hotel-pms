package com.ssafy.hotelpms.ai.proposal.roomassign;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.Preference;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomOption;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomScore;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomScore.Readiness;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomScorer;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RoomScorerTest {

    private static final OffsetDateTime ARRIVAL = OffsetDateTime.parse("2026-12-04T15:00:00+09:00");

    @DisplayName("선호 태그가 맞을수록 점수가 높다")
    @Test
    void scoresMatchedTags() {
        Preference quiet = Preference.parsed(List.of("HIGH_FLOOR", "FAR_ELEVATOR", "AWAY_FROM_ROAD"));
        RoomScore twoMatched = RoomScorer.score(arrival(false), quiet,
                room("908", true, null, List.of("HIGH_FLOOR", "FAR_ELEVATOR")));
        RoomScore none = RoomScorer.score(arrival(false), quiet, room("305", true, null, List.of("LOW_FLOOR")));

        assertThat(twoMatched.matched()).containsExactly("HIGH_FLOOR", "FAR_ELEVATOR");
        assertThat(twoMatched.score()).isEqualTo(2 * RoomScorer.PER_MATCHED_TAG + RoomScorer.READY);
        assertThat(none.matched()).isEmpty();
        assertThat(none.score()).isEqualTo(RoomScorer.READY);
    }

    @DisplayName("도착 일시까지 청소가 끝나는 방을 더 높게 본다(BR-16)")
    @Test
    void scoresReadiness() {
        RoomScore ready = RoomScorer.score(arrival(false), Preference.none(), room("701", true, null, List.of()));
        RoomScore doneBefore = RoomScorer.score(arrival(false), Preference.none(),
                room("702", false, ARRIVAL.minusMinutes(30), List.of()));
        RoomScore doneAfter = RoomScorer.score(arrival(false), Preference.none(),
                room("703", false, ARRIVAL.plusMinutes(30), List.of()));
        RoomScore unassignedTask = RoomScorer.score(arrival(false), Preference.none(),
                room("704", false, null, List.of()));

        assertThat(ready.readiness()).isEqualTo(Readiness.READY);
        assertThat(doneBefore.readiness()).isEqualTo(Readiness.DONE_BY_ARRIVAL);
        assertThat(doneAfter.readiness()).isEqualTo(Readiness.UNKNOWN);
        assertThat(unassignedTask.readiness()).isEqualTo(Readiness.UNKNOWN);
        assertThat(ready.score()).isGreaterThan(doneBefore.score());
        assertThat(doneBefore.score()).isGreaterThan(doneAfter.score());
    }

    @DisplayName("재방문 게스트는 같은 방도 점수가 높고, 상위 타입은 순위 차이만큼 낮다")
    @Test
    void scoresRevisitAndUpgrade() {
        RoomOption room = room("801", true, null, List.of());
        RoomOption upgrade = new RoomOption(2, "1001", 10, "DLX", List.of(), true, null, 3L, 2);

        assertThat(RoomScorer.score(arrival(true), Preference.none(), room).score())
                .isEqualTo(RoomScorer.READY + RoomScorer.REVISIT);
        assertThat(RoomScorer.score(arrival(false), Preference.none(), upgrade).score())
                .isEqualTo(RoomScorer.READY - 2 * RoomScorer.PER_UPGRADE_RANK);
    }

    private static ArrivalRequest arrival(boolean revisit) {
        return new ArrivalRequest(1, "R261204-0001", 1, 1, 1, ARRIVAL.toLocalDate(),
                ARRIVAL.toLocalDate().plusDays(1), 2, null, ARRIVAL, null, null, revisit, 0);
    }

    private static RoomOption room(String roomNo, boolean ready, OffsetDateTime doneAt, List<String> features) {
        return new RoomOption(Long.parseLong(roomNo), roomNo, Integer.parseInt(roomNo.substring(0, 1)), "STD",
                features, ready, doneAt, null, 0);
    }
}
