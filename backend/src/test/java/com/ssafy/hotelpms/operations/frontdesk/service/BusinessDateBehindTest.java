package com.ssafy.hotelpms.operations.frontdesk.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BusinessDateBehindTest {

    private static final LocalDate DEC_04 = LocalDate.parse("2026-12-04");
    private static final LocalTime TWO_AM = LocalTime.of(2, 0);

    @Test
    @DisplayName("영업일 밀림: 마감 시각(02:00) 전까지는 전날 영업일이 정상, 마감 시각부터 밀림")
    void behind_boundaryAtNightAuditTime() {
        assertThat(FrontDeskSummaryService.isBusinessDateBehind(DEC_04, TWO_AM,
                OffsetDateTime.parse("2026-12-04T23:59:00+09:00"))).isFalse();
        assertThat(FrontDeskSummaryService.isBusinessDateBehind(DEC_04, TWO_AM,
                OffsetDateTime.parse("2026-12-05T01:59:00+09:00"))).isFalse();
        assertThat(FrontDeskSummaryService.isBusinessDateBehind(DEC_04, TWO_AM,
                OffsetDateTime.parse("2026-12-05T02:00:00+09:00"))).isTrue();
    }

    @Test
    @DisplayName("영업일 밀림: 서울 시각으로 판단(UTC로 들어와도 같음)")
    void behind_usesSeoulTime() {
        // 2026-12-04T17:30Z = 서울 12/5 02:30
        assertThat(FrontDeskSummaryService.isBusinessDateBehind(DEC_04, TWO_AM,
                OffsetDateTime.parse("2026-12-04T17:30:00Z"))).isTrue();
        assertThat(FrontDeskSummaryService.isBusinessDateBehind(DEC_04, TWO_AM,
                OffsetDateTime.parse("2026-12-04T16:30:00Z"))).isFalse();
    }
}
