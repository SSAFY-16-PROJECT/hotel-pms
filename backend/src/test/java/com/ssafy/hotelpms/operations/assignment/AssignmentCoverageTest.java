package com.ssafy.hotelpms.operations.assignment;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.operations.assignment.domain.AssignmentCoverage;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AssignmentCoverageTest {

    private static final LocalDate DEC_04 = LocalDate.parse("2026-12-04");
    private static final LocalDate DEC_05 = LocalDate.parse("2026-12-05");
    private static final LocalDate DEC_06 = LocalDate.parse("2026-12-06");
    private static final LocalDate DEC_07 = LocalDate.parse("2026-12-07");

    @Test
    @DisplayName("빈틈없이 덮음: 배정 하나, 객실 변경으로 이어진 두 배정")
    void covers_continuous_true() {
        assertThat(AssignmentCoverage.of(List.of(assignment(101, DEC_04, DEC_07))).covers(DEC_04, DEC_07))
                .isTrue();
        assertThat(AssignmentCoverage.of(List.of(assignment(102, DEC_05, DEC_07), assignment(101, DEC_04, DEC_05)))
                .covers(DEC_04, DEC_07)).isTrue();
    }

    @Test
    @DisplayName("덮지 못함: 첫 밤 없음, 중간 빔, 마지막 밤 없음, 해제된 배정만, 배정 없음")
    void covers_gap_false() {
        assertThat(AssignmentCoverage.of(List.of(assignment(101, DEC_05, DEC_07))).covers(DEC_04, DEC_07))
                .isFalse();
        assertThat(AssignmentCoverage.of(List.of(assignment(101, DEC_04, DEC_05), assignment(102, DEC_06, DEC_07)))
                .covers(DEC_04, DEC_07)).isFalse();
        assertThat(AssignmentCoverage.of(List.of(assignment(101, DEC_04, DEC_06))).covers(DEC_04, DEC_07))
                .isFalse();
        RoomAssignment released = assignment(101, DEC_04, DEC_07);
        released.release();
        assertThat(AssignmentCoverage.of(List.of(released)).covers(DEC_04, DEC_07)).isFalse();
        assertThat(AssignmentCoverage.of(List.of()).covers(DEC_04, DEC_07)).isFalse();
    }

    @Test
    @DisplayName("밤의 호실: 끝 날짜는 포함하지 않음, 마지막 배정은 가장 늦게 시작한 배정")
    void onAndLast_halfOpen() {
        AssignmentCoverage coverage = AssignmentCoverage.of(
                List.of(assignment(102, DEC_05, DEC_07), assignment(101, DEC_04, DEC_05)));

        assertThat(coverage.on(DEC_04)).map(RoomAssignment::getRoomId).contains(101L);
        assertThat(coverage.on(DEC_05)).map(RoomAssignment::getRoomId).contains(102L);
        assertThat(coverage.on(DEC_07)).isEmpty();
        assertThat(coverage.last()).map(RoomAssignment::getRoomId).contains(102L);
    }

    private static RoomAssignment assignment(long roomId, LocalDate start, LocalDate end) {
        return RoomAssignment.create(1, roomId, start, end, 1, null);
    }
}
