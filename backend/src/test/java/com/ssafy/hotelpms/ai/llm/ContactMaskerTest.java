package com.ssafy.hotelpms.ai.llm;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.ai.llm.domain.ContactMasker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ContactMaskerTest {

    @DisplayName("전화번호·이메일 모양은 [연락처]로 바꾸고 나머지 글은 그대로 둔다(BR-12)")
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "늦게 도착하면 010-1234-5678로 연락 주세요|늦게 도착하면 [연락처]로 연락 주세요",
            "연락처 01012345678|연락처 [연락처]",
            "+82 10-1234-5678 로 문자|[연락처] 로 문자",
            "회사 02-123-4567|회사 [연락처]",
            "메일 guest.kim@example.com 으로 영수증|메일 [연락처] 으로 영수증",
            "고층, 조용한 방 부탁드립니다|고층, 조용한 방 부탁드립니다",
            "2026-12-19 도착, 2명|2026-12-19 도착, 2명",
            "12월 24일 기념일, 욕조 있는 방|12월 24일 기념일, 욕조 있는 방",
            "R261218-0003 예약 취소해 줘|R261218-0003 예약 취소해 줘",
            "R261218-0003 손님 번호 010-1234-5678|R261218-0003 손님 번호 [연락처]",
    })
    void masksContacts(String text, String expected) {
        assertThat(ContactMasker.mask(text)).isEqualTo(expected);
    }

    @DisplayName("빈 값은 그대로 돌려준다")
    @ParameterizedTest
    @CsvSource(value = {"''", "' '"})
    void keepsBlank(String text) {
        assertThat(ContactMasker.mask(text)).isEqualTo(text);
        assertThat(ContactMasker.mask(null)).isNull();
    }
}
