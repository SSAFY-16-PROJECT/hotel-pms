package com.ssafy.hotelpms.ai.proposal.hkassign;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.ai.proposal.hkassign.domain.CleaningJob;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.HkAllocator;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.HkAssignment;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.StaffQueue;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.StaffQueue.CurrentTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingPriority;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskType;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class HkAllocatorTest {

    private static final HousekeepingTaskType CHECKOUT = HousekeepingTaskType.CHECKOUT;
    private static final HousekeepingTaskType STAYOVER = HousekeepingTaskType.STAYOVER;
    private static final OffsetDateTime CHECK_IN = at(15);

    @Test
    @DisplayName("40실 5명: 한 사람당 작업 수 차이 2 이내, 도착 방은 각자 목록 앞쪽, 모든 작업이 한 번씩(완료 조건)")
    void fortyRoomsFiveStaff() {
        for (int seed = 0; seed < 100; seed++) {
            List<CleaningJob> jobs = randomJobs(new Random(seed), 40);

            List<HkAssignment> result = HkAllocator.allocate(jobs, staff(5), at(11), 30);

            assertThat(result).extracting(assignment -> assignment.job().taskId())
                    .containsExactlyInAnyOrderElementsOf(jobs.stream().map(CleaningJob::taskId).toList());
            Map<Long, List<HkAssignment>> byStaff = byStaff(result);
            assertThat(gap(byStaff, 5)).as("seed %d", seed).isLessThanOrEqualTo(2);
            byStaff.values().forEach(mine -> {
                List<Boolean> arrivals = mine.stream().map(assignment -> assignment.job().isArrival()).toList();
                assertThat(arrivals).isSortedAccordingTo(Comparator.reverseOrder());
                assertThat(mine).extracting(HkAssignment::seq).doesNotHaveDuplicates();
            });
        }
    }

    @Test
    @DisplayName("인원과 작업 수를 바꿔도 작업 수 차이는 2 이내")
    void anySize() {
        for (int seed = 0; seed < 100; seed++) {
            Random random = new Random(seed);
            int people = 2 + random.nextInt(6);
            List<CleaningJob> jobs = randomJobs(random, 1 + random.nextInt(60));

            List<HkAssignment> result = HkAllocator.allocate(jobs, staff(people), at(9 + random.nextInt(9)), 30);

            assertThat(gap(byStaff(result), people)).as("seed %d", seed).isLessThanOrEqualTo(2);
        }
    }

    @Test
    @DisplayName("입력 순서가 달라도 결과가 같음")
    void deterministic() {
        List<CleaningJob> jobs = randomJobs(new Random(7), 30);
        List<CleaningJob> shuffled = new ArrayList<>(jobs);
        Collections.shuffle(shuffled, new Random(1));

        assertThat(HkAllocator.allocate(shuffled, staff(4), at(11), 30))
                .isEqualTo(HkAllocator.allocate(jobs, staff(4), at(11), 30));
    }

    @Test
    @DisplayName("층끼리 묶고, 10층을 1층 옆으로 보지 않음")
    void groupsFloors() {
        List<CleaningJob> jobs = List.of(job("101", CHECKOUT), job("102", CHECKOUT), job("201", CHECKOUT),
                job("901", CHECKOUT), job("1001", CHECKOUT), job("1002", CHECKOUT));

        List<HkAssignment> result = HkAllocator.allocate(jobs, staff(2), at(11), 30);

        assertThat(byStaff(result).values()).extracting(HkAllocatorTest::rooms)
                .containsExactlyInAnyOrder(List.of("101", "102", "201"), List.of("901", "1001", "1002"));
    }

    @Test
    @DisplayName("같은 시각에 도착하는 두 방은 층이 같아도 두 사람에게 나눔")
    void splitsSimultaneousArrivals() {
        List<CleaningJob> jobs = List.of(arrival("801", 13), arrival("802", 13), arrival("301", 20),
                arrival("302", 20));

        List<HkAssignment> result = HkAllocator.allocate(jobs, staff(2), at(12), 30);

        assertThat(byStaff(result).values()).allSatisfy(mine ->
                assertThat(mine.getFirst().job().floor()).isEqualTo(8));
    }

    @Test
    @DisplayName("다시 실행: 급한 방은 청소 중인 방 다음, 남은 연박 정비 앞 번호")
    void secondRunPutsUrgentFirst() {
        StaffQueue person = new StaffQueue(1, "직원1", List.of(STAYOVER), waiting(STAYOVER, 5, 2),
                List.of(waiting(STAYOVER, 5, 3), waiting(STAYOVER, 5, 4)), 2);

        List<HkAssignment> result = HkAllocator.allocate(List.of(arrival("501", 14), job("502", STAYOVER)),
                List.of(person), at(11), 30);

        assertThat(result).extracting(assignment -> assignment.job().roomNo()).containsExactly("501", "502");
        assertThat(result).extracting(HkAssignment::seq).containsExactly(3, 6);
        assertThat(result.getFirst().sameFloorCount()).isEqualTo(5);
    }

    @Test
    @DisplayName("체크아웃이 한 건씩 생기고 바로 끝나도 같은 사람에게 몰리지 않음")
    void countsFinishedTasks() {
        Map<Long, List<HousekeepingTaskType>> finished = new HashMap<>();
        for (String roomNo : List.of("101", "302", "503", "704", "905", "106", "307", "508", "701", "902")) {
            List<StaffQueue> people = new ArrayList<>();
            for (long id = 1; id <= 5; id++) {
                List<HousekeepingTaskType> done = finished.getOrDefault(id, List.of());
                people.add(new StaffQueue(id, "직원" + id, done, null, List.of(), done.size()));
            }
            HkAssignment assigned = HkAllocator.allocate(List.of(job(roomNo, CHECKOUT)), people, at(11), 30)
                    .getFirst();
            finished.computeIfAbsent(assigned.assigneeId(), id -> new ArrayList<>()).add(CHECKOUT);
        }

        assertThat(finished.values()).hasSize(5).allSatisfy(done -> assertThat(done).hasSize(2));
    }

    @Test
    @DisplayName("관리자가 한 사람에게 이미 8건을 맡겼으면 나머지 사람끼리 고르게 나눔")
    void overloadedStaffGetsNothing() {
        List<CurrentTask> given = new ArrayList<>();
        for (int seq = 1; seq <= 8; seq++) {
            given.add(waiting(STAYOVER, 1, seq));
        }
        List<StaffQueue> people = new ArrayList<>(staff(5));
        people.set(0, new StaffQueue(1, "직원1", List.of(), null, given, 0));
        List<CleaningJob> jobs = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            jobs.add(job("20" + i, STAYOVER));
        }

        Map<Long, List<HkAssignment>> byStaff = byStaff(HkAllocator.allocate(jobs, people, at(11), 30));

        assertThat(byStaff).containsOnlyKeys(2L, 3L, 4L, 5L);
        assertThat(byStaff.values()).allSatisfy(mine -> assertThat(mine).hasSize(2));
    }

    @Test
    @DisplayName("영업일과 실제 시각이 하루 어긋나도 도착 방을 나누고 작업 수를 맞춤")
    void clockMismatch() {
        List<CleaningJob> jobs = randomJobs(new Random(3), 20);

        for (int days : List.of(-1, 1, 18)) {
            List<HkAssignment> result = HkAllocator.allocate(jobs, staff(5), at(11).plusDays(days), 30);

            Map<Long, Long> arrivals = result.stream().filter(assignment -> assignment.job().isArrival())
                    .collect(Collectors.groupingBy(HkAssignment::assigneeId, Collectors.counting()));
            assertThat(gap(byStaff(result), 5)).isLessThanOrEqualTo(2);
            assertThat(arrivals).hasSize(5);
        }
    }

    @Test
    @DisplayName("작업이나 직원이 없으면 빈 결과")
    void empty() {
        assertThat(HkAllocator.allocate(List.of(), staff(2), at(11), 30)).isEmpty();
        assertThat(HkAllocator.allocate(List.of(job("101", CHECKOUT)), List.of(), at(11), 30)).isEmpty();
    }

    private static int gap(Map<Long, List<HkAssignment>> byStaff, int people) {
        int max = byStaff.values().stream().mapToInt(List::size).max().orElse(0);
        int min = byStaff.size() < people ? 0 : byStaff.values().stream().mapToInt(List::size).min().orElse(0);
        return max - min;
    }

    private static Map<Long, List<HkAssignment>> byStaff(List<HkAssignment> assignments) {
        return assignments.stream().sorted(Comparator.comparingInt(HkAssignment::seq))
                .collect(Collectors.groupingBy(HkAssignment::assigneeId));
    }

    private static List<String> rooms(List<HkAssignment> assignments) {
        return assignments.stream().map(assignment -> assignment.job().roomNo()).toList();
    }

    private static List<StaffQueue> staff(int count) {
        List<StaffQueue> people = new ArrayList<>();
        for (long id = 1; id <= count; id++) {
            people.add(new StaffQueue(id, "직원" + id, List.of(), null, List.of(), 0));
        }
        return people;
    }

    private static List<CleaningJob> randomJobs(Random random, int count) {
        List<String> rooms = new ArrayList<>();
        for (int floor = 1; floor <= 10; floor++) {
            for (int no = 1; no <= 8; no++) {
                rooms.add("%d%02d".formatted(floor, no));
            }
        }
        Collections.shuffle(rooms, random);
        List<CleaningJob> jobs = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            jobs.add(i < count * 3 / 10 ? arrival(rooms.get(i), 13 + random.nextInt(6))
                    : job(rooms.get(i), i < count * 6 / 10 ? CHECKOUT : STAYOVER));
        }
        return jobs;
    }

    private static CleaningJob job(String roomNo, HousekeepingTaskType type) {
        return job(roomNo, type, null);
    }

    private static CleaningJob arrival(String roomNo, int hour) {
        return job(roomNo, CHECKOUT, at(hour));
    }

    private static CleaningJob job(String roomNo, HousekeepingTaskType type, OffsetDateTime arrivalAt) {
        int number = Integer.parseInt(roomNo);
        return new CleaningJob(number, 0, number, roomNo, number / 100, type,
                HousekeepingPriority.of(type, arrivalAt, CHECK_IN), null);
    }

    private static CurrentTask waiting(HousekeepingTaskType type, int floor, int seq) {
        return new CurrentTask(type, floor, HousekeepingPriority.of(type, null, CHECK_IN), seq);
    }

    private static OffsetDateTime at(int hour) {
        return OffsetDateTime.parse("2026-12-04T%02d:00:00+09:00".formatted(hour));
    }
}
