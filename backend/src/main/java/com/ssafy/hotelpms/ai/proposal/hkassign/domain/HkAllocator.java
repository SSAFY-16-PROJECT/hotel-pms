package com.ssafy.hotelpms.ai.proposal.hkassign.domain;

import com.ssafy.hotelpms.ai.proposal.hkassign.domain.StaffQueue.CurrentTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingOrder;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingPriority;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskType;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

public final class HkAllocator {

    static final int MAX_COUNT_GAP = 2;
    private static final int CHECKOUT_LOAD = 3;
    private static final int STAYOVER_LOAD = 2;
    private static final int PER_COUNT_OVER = 10_000;
    private static final int PER_LOAD_SQUARE = 2;
    private static final int PER_FLOOR = 10;
    private static final int PER_ARRIVAL_POSITION = 15;
    private static final int READY_BEFORE_ARRIVAL_MINUTES = 30;
    private static final int MAX_ROUNDS = 1_000;

    private final List<CleaningJob> jobs;
    private final List<StaffQueue> staff;
    private final OffsetDateTime now;
    private final int minutesPerTask;
    private final int[] owner;
    private final int[] counts;
    private final long[] costs;

    private HkAllocator(List<CleaningJob> jobs, List<StaffQueue> staff, OffsetDateTime now, int minutesPerTask) {
        this.jobs = jobs.stream().sorted(CleaningJob.BY_URGENCY).toList();
        this.staff = staff;
        this.now = now;
        this.minutesPerTask = minutesPerTask;
        this.owner = new int[jobs.size()];
        this.counts = new int[staff.size()];
        this.costs = new long[staff.size()];
    }

    public static List<HkAssignment> allocate(List<CleaningJob> jobs, List<StaffQueue> staff, OffsetDateTime now,
            int minutesPerTask) {
        if (jobs.isEmpty() || staff.isEmpty()) {
            return List.of();
        }
        return new HkAllocator(jobs, staff, now, minutesPerTask).run();
    }

    private List<HkAssignment> run() {
        cutByFloor();
        for (int s = 0; s < staff.size(); s++) {
            refresh(s);
        }
        int round = 0;
        while (round < MAX_ROUNDS && improve()) {
            round++;
        }
        List<HkAssignment> assignments = new ArrayList<>();
        for (int s = 0; s < staff.size(); s++) {
            assignments.addAll(assignmentsOf(s));
        }
        return assignments;
    }

    private void cutByFloor() {
        List<CleaningJob> byFloor = jobs.stream().sorted(CleaningJob.BY_FLOOR).toList();
        int total = jobs.stream().mapToInt(job -> loadOf(job.taskType())).sum();
        int passed = 0;
        for (CleaningJob job : byFloor) {
            int load = loadOf(job.taskType());
            owner[jobs.indexOf(job)] = (2 * passed + load) * staff.size() / (2 * total);
            passed += load;
        }
    }

    private boolean improve() {
        long best = totalCost();
        int bestJob = -1;
        int bestOther = -1;
        int bestStaff = -1;
        for (int i = 0; i < jobs.size(); i++) {
            int from = owner[i];
            for (int to = 0; to < staff.size(); to++) {
                if (to == from) {
                    continue;
                }
                long cost = costAfter(i, to, -1);
                if (cost < best) {
                    best = cost;
                    bestJob = i;
                    bestOther = -1;
                    bestStaff = to;
                }
            }
            for (int j = i + 1; j < jobs.size(); j++) {
                if (owner[j] == from) {
                    continue;
                }
                long cost = costAfter(i, owner[j], j);
                if (cost < best) {
                    best = cost;
                    bestJob = i;
                    bestOther = j;
                    bestStaff = owner[j];
                }
            }
        }
        if (bestJob < 0) {
            return false;
        }
        change(bestJob, bestStaff, bestOther);
        return true;
    }

    private long costAfter(int job, int to, int other) {
        int from = owner[job];
        change(job, to, other);
        long cost = totalCost();
        change(job, from, other);
        return cost;
    }

    private void change(int job, int to, int other) {
        int from = owner[job];
        owner[job] = to;
        if (other >= 0) {
            owner[other] = from;
        }
        refresh(from);
        refresh(to);
    }

    private long totalCost() {
        long cost = 0;
        for (int a = 0; a < staff.size(); a++) {
            cost += costs[a];
            for (int b = a + 1; b < staff.size(); b++) {
                cost += (long) PER_COUNT_OVER * Math.max(0, Math.abs(counts[a] - counts[b]) - MAX_COUNT_GAP);
            }
        }
        return cost;
    }

    private void refresh(int s) {
        StaffQueue person = staff.get(s);
        List<Entry> queue = queueOf(s);
        int load = person.finished().stream().mapToInt(HkAllocator::loadOf).sum()
                + queue.stream().mapToInt(entry -> loadOf(entry.taskType())).sum();
        long cost = (long) PER_LOAD_SQUARE * load * load
                + PER_FLOOR * queue.stream().mapToInt(Entry::floor).distinct().count();
        for (int i = 0; i < queue.size(); i++) {
            OffsetDateTime arrivalAt = queue.get(i).priority().arrivalAt();
            if (arrivalAt != null) {
                OffsetDateTime doneAt = now.plusMinutes((long) (i + 1) * minutesPerTask);
                long late = Duration.between(arrivalAt.minusMinutes(READY_BEFORE_ARRIVAL_MINUTES), doneAt).toMinutes();
                cost += (long) PER_ARRIVAL_POSITION * (i + 1) + Math.max(0, late);
            }
        }
        counts[s] = person.finished().size() + queue.size();
        costs[s] = cost;
    }

    private List<Entry> queueOf(int s) {
        StaffQueue person = staff.get(s);
        List<Entry> waiting = new ArrayList<>();
        person.waiting().forEach(task -> waiting.add(Entry.of(task)));
        List<HousekeepingPriority> priorities = new ArrayList<>(
                person.waiting().stream().map(CurrentTask::priority).toList());
        for (int i = 0; i < jobs.size(); i++) {
            if (owner[i] == s) {
                CleaningJob job = jobs.get(i);
                int index = HousekeepingOrder.insertIndex(priorities, job.priority());
                priorities.add(index, job.priority());
                waiting.add(index, new Entry(job, job.taskType(), job.floor(), job.priority(), null));
            }
        }
        if (person.cleaning() != null) {
            waiting.addFirst(Entry.of(person.cleaning()));
        }
        return waiting;
    }

    private List<HkAssignment> assignmentsOf(int s) {
        StaffQueue person = staff.get(s);
        List<Entry> queue = queueOf(s);
        List<Entry> waiting = person.cleaning() == null ? queue : queue.subList(1, queue.size());
        List<Integer> seqs = HousekeepingOrder.seqs(waiting.stream().map(Entry::seq).toList(),
                person.lastStartedSeq());
        List<HkAssignment> assignments = new ArrayList<>();
        for (int i = 0; i < waiting.size(); i++) {
            Entry entry = waiting.get(i);
            if (entry.job() != null) {
                int sameFloor = (int) queue.stream().filter(other -> other.floor() == entry.floor()).count();
                assignments.add(new HkAssignment(entry.job(), person.userId(), person.name(), seqs.get(i),
                        sameFloor));
            }
        }
        return assignments;
    }

    private static int loadOf(HousekeepingTaskType type) {
        return type == HousekeepingTaskType.CHECKOUT ? CHECKOUT_LOAD : STAYOVER_LOAD;
    }

    private record Entry(CleaningJob job, HousekeepingTaskType taskType, int floor, HousekeepingPriority priority,
            Integer seq) {

        static Entry of(CurrentTask task) {
            return new Entry(null, task.taskType(), task.floor(), task.priority(), task.seq());
        }
    }
}
