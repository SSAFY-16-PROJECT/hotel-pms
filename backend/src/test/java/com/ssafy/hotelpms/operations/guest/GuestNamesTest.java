package com.ssafy.hotelpms.operations.guest;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class GuestNamesTest {

    @Test
    @DisplayName("같은 이름: 한글은 공백 무시, 영문은 대소문자·공백 하나로, 둘 중 하나만 같아도 같음")
    void isSameName_normalized_true() {
        assertThat(GuestNames.isSameName("김 민지", "김민지", null)).isTrue();
        assertThat(GuestNames.isSameName("min ji   kim", null, "MIN JI KIM")).isTrue();
        assertThat(GuestNames.isSameName("OH SERIN", "오세린", "OH SERIN")).isTrue();
    }

    @Test
    @DisplayName("한 칸 이름: 한글이 하나라도 있으면 한글 이름")
    void isKorean_hangul_true() {
        assertThat(GuestNames.isKorean("박지훈")).isTrue();
        assertThat(GuestNames.isKorean("Park 지훈")).isTrue();
        assertThat(GuestNames.isKorean("JOHN SMITH")).isFalse();
        assertThat(GuestNames.isKorean(null)).isFalse();
    }

    @Test
    @DisplayName("다른 이름: 한글·영문 모두 다름")
    void isSameName_different_false() {
        assertThat(GuestNames.isSameName("김민지", "김민수", "KIM MINSU")).isFalse();
        assertThat(GuestNames.isSameName("SATO KEN", null, "SATO KENJI")).isFalse();
    }
}
