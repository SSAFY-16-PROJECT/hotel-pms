package com.ssafy.hotelpms.ai.proposal.roomassign;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.Preference;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PreferenceTest {

    @DisplayName("모르는 태그와 커넥팅은 버린다(D-07, D-32)")
    @Test
    void dropsUnknownTags() {
        Preference preference = Preference.parsed(List.of("HIGH_FLOOR", "CONNECTING", "quiet", "BATHTUB"));

        assertThat(preference.tags()).containsExactly("HIGH_FLOOR", "BATHTUB");
        assertThat(preference.parsed()).isTrue();
    }

    @DisplayName("서로 반대인 태그가 함께 오면 둘 다 버린다")
    @Test
    void dropsOpposites() {
        Preference preference = Preference.parsed(
                List.of("HIGH_FLOOR", "LOW_FLOOR", "FAR_ELEVATOR", "NEAR_ELEVATOR", "CORNER", "CORNER"));

        assertThat(preference.tags()).containsExactly("CORNER");
    }

    @DisplayName("호실 특징 가운데 선호와 맞는 것만 요청 순서대로 돌려준다")
    @Test
    void matchesRoomFeatures() {
        Preference preference = Preference.parsed(List.of("FAR_ELEVATOR", "HIGH_FLOOR", "BATHTUB"));

        assertThat(preference.matchedBy(List.of("HIGH_FLOOR", "CITY_VIEW", "FAR_ELEVATOR")))
                .containsExactly("FAR_ELEVATOR", "HIGH_FLOOR");
    }

    @DisplayName("해석 실패는 선호 없음이고, 요청이 없을 때는 실패가 아니다(UC-21 3e)")
    @Test
    void failedAndNone() {
        assertThat(Preference.failed().tags()).isEmpty();
        assertThat(Preference.failed().parsed()).isFalse();
        assertThat(Preference.none().parsed()).isTrue();
    }
}
