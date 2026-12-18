package com.ssafy.hotelpms.operations.housekeeping.service;

import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingProgress;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// 청소 진행 표시(OP-02, OP-05, OP-06)
@Component
public class HousekeepingQueue {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    // 담당자 작업 순서: 진행 중 → 지정 순서(seq) → 만든 순
    private static final Comparator<HousekeepingTask> QUEUE_ORDER = Comparator
            .comparing((HousekeepingTask task) -> task.getStatus() != HousekeepingTaskStatus.IN_PROGRESS)
            .thenComparing(HousekeepingTask::getSeq, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(HousekeepingTask::getId);

    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final AppUserRepository appUserRepository;
    private final int minutesPerTask;

    public HousekeepingQueue(HousekeepingTaskRepository housekeepingTaskRepository,
            AppUserRepository appUserRepository,
            @Value("${pms.housekeeping.minutes-per-task}") int minutesPerTask) {
        this.housekeepingTaskRepository = housekeepingTaskRepository;
        this.appUserRepository = appUserRepository;
        this.minutesPerTask = minutesPerTask;
    }

    @Transactional(readOnly = true)
    public Map<Long, HousekeepingProgress> findOpenByRoom(LocalDate businessDate) {
        List<HousekeepingTask> tasks = housekeepingTaskRepository.findOpenByBusinessDate(businessDate);
        Map<Long, String> names = appUserRepository.findAllById(tasks.stream()
                        .map(HousekeepingTask::getAssigneeId).filter(Objects::nonNull).distinct().toList())
                .stream()
                .collect(Collectors.toMap(AppUser::getId, AppUser::getName));
        Map<Long, List<HousekeepingTask>> queues = tasks.stream()
                .filter(task -> task.getAssigneeId() != null)
                .sorted(QUEUE_ORDER)
                .collect(Collectors.groupingBy(HousekeepingTask::getAssigneeId));

        OffsetDateTime now = OffsetDateTime.now(SEOUL).truncatedTo(ChronoUnit.MINUTES);
        Map<Long, HousekeepingProgress> byRoom = new HashMap<>();
        tasks.stream()
                .sorted(QUEUE_ORDER)
                .forEach(task -> byRoom.putIfAbsent(task.getRoomId(), progressOf(task, queues, names, now)));
        return byRoom;
    }

    // 완료 예상: 지금 + 순서 × 평균 정비 시간
    private HousekeepingProgress progressOf(HousekeepingTask task, Map<Long, List<HousekeepingTask>> queues,
            Map<Long, String> names, OffsetDateTime now) {
        if (task.getAssigneeId() == null) {
            return new HousekeepingProgress(task.getId(), task.getStatus().name(), null, null, null);
        }
        int position = queues.get(task.getAssigneeId()).indexOf(task) + 1;
        return new HousekeepingProgress(task.getId(), task.getStatus().name(), names.get(task.getAssigneeId()),
                position, now.plusMinutes((long) position * minutesPerTask));
    }
}
