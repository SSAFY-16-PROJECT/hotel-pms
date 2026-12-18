package com.ssafy.hotelpms.operations.assignment.domain;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

// 한 예약의 유효 배정들. 예약별 배타 제약으로 서로 겹치지 않음
public final class AssignmentCoverage {

    private final List<RoomAssignment> assignments;

    private AssignmentCoverage(List<RoomAssignment> assignments) {
        this.assignments = assignments.stream()
                .filter(assignment -> assignment.getReleasedAt() == null)
                .sorted(Comparator.comparing(RoomAssignment::getStartDate))
                .toList();
    }

    public static AssignmentCoverage of(List<RoomAssignment> assignments) {
        return new AssignmentCoverage(assignments);
    }

    // 체크인 조건: [from, to)를 빈틈없이 덮음(FR-B4-03)
    public boolean covers(LocalDate from, LocalDate to) {
        LocalDate covered = from;
        for (RoomAssignment assignment : assignments) {
            if (!assignment.getEndDate().isAfter(covered)) {
                continue;
            }
            if (assignment.getStartDate().isAfter(covered)) {
                return false;
            }
            covered = assignment.getEndDate();
            if (!covered.isBefore(to)) {
                return true;
            }
        }
        return !covered.isBefore(to);
    }

    public Optional<RoomAssignment> on(LocalDate night) {
        return assignments.stream().filter(assignment -> assignment.covers(night)).findFirst();
    }

    // 시작일 순
    public List<RoomAssignment> assignments() {
        return assignments;
    }

    public Optional<RoomAssignment> last() {
        return assignments.isEmpty() ? Optional.empty() : Optional.of(assignments.getLast());
    }
}
