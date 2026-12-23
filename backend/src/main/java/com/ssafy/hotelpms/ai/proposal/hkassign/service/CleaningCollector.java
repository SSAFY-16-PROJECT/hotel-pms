package com.ssafy.hotelpms.ai.proposal.hkassign.service;

import com.ssafy.hotelpms.ai.llm.domain.ContactMasker;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.CleaningJob;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.StaffQueue;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.StaffQueue.CurrentTask;
import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingOrder;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingPriority;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import com.ssafy.hotelpms.operations.housekeeping.service.Housekeepers;
import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import com.ssafy.hotelpms.operations.room.dto.RoomArrival;
import com.ssafy.hotelpms.operations.room.dto.RoomDay;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import com.ssafy.hotelpms.operations.room.service.RoomDayLookup;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
class CleaningCollector {

    private static final Pattern REPORTER = Pattern.compile(
            "(?m)^\\[\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2} [^\\]\\r\\n]*\\] *");

    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final RoomRepository roomRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final RoomDayLookup roomDayLookup;
    private final Housekeepers housekeepers;

    @Transactional(readOnly = true)
    public Cleaning collect(HotelSettingResponse setting) {
        LocalDate businessDate = setting.currentBusinessDate();
        List<HousekeepingTask> tasks = housekeepingTaskRepository.findByBusinessDate(businessDate);
        Map<Long, Room> rooms = roomRepository.findAllById(
                        tasks.stream().map(HousekeepingTask::getRoomId).distinct().toList()).stream()
                .collect(Collectors.toMap(Room::getId, Function.identity()));
        Set<Long> outOfOrder = roomOutOfOrderRepository.findOverlapping(businessDate, businessDate).stream()
                .map(RoomOutOfOrder::getRoomId)
                .collect(Collectors.toSet());
        RoomDay day = roomDayLookup.find(setting);
        OffsetDateTime checkInAt = StayTimes.at(businessDate, setting.checkInTime());
        Function<HousekeepingTask, HousekeepingPriority> priorityOf = task -> {
            RoomArrival arrival = day.arrivalOf(task.getRoomId());
            return HousekeepingPriority.of(task.getTaskType(), arrival == null ? null : arrival.arrivalAt(),
                    checkInAt);
        };

        List<CleaningJob> jobs = tasks.stream()
                .filter(task -> task.getStatus() == HousekeepingTaskStatus.UNASSIGNED)
                .filter(task -> needsCleaning(rooms.get(task.getRoomId()), outOfOrder))
                .map(task -> jobOf(task, rooms.get(task.getRoomId()), priorityOf.apply(task)))
                .toList();
        List<StaffQueue> staff = housekeepers.load().active().stream()
                .map(user -> queueOf(user, tasks, rooms, priorityOf))
                .toList();
        return new Cleaning(jobs, staff);
    }

    private static boolean needsCleaning(Room room, Set<Long> outOfOrder) {
        return room.isActive() && room.getHkStatus() == HkStatus.DIRTY && !outOfOrder.contains(room.getId());
    }

    private static CleaningJob jobOf(HousekeepingTask task, Room room, HousekeepingPriority priority) {
        return new CleaningJob(task.getId(), task.getVersion(), room.getId(), room.getRoomNo(), room.getFloor(),
                task.getTaskType(), priority, memoOf(room));
    }

    private static String memoOf(Room room) {
        return room.getMemo() == null ? null
                : ContactMasker.mask(REPORTER.matcher(room.getMemo()).replaceAll(""));
    }

    private static StaffQueue queueOf(AppUser user, List<HousekeepingTask> tasks, Map<Long, Room> rooms,
            Function<HousekeepingTask, HousekeepingPriority> priorityOf) {
        List<HousekeepingTask> mine = tasks.stream()
                .filter(task -> user.getId().equals(task.getAssigneeId()))
                .toList();
        Function<HousekeepingTask, CurrentTask> current = task -> new CurrentTask(task.getTaskType(),
                rooms.get(task.getRoomId()).getFloor(), priorityOf.apply(task),
                task.getSeq() == null ? null : task.getSeq().intValue());
        return new StaffQueue(user.getId(), user.getName(),
                mine.stream()
                        .filter(task -> task.getStatus() == HousekeepingTaskStatus.DONE)
                        .map(HousekeepingTask::getTaskType)
                        .toList(),
                mine.stream()
                        .filter(task -> task.getStatus() == HousekeepingTaskStatus.IN_PROGRESS)
                        .findFirst()
                        .map(current)
                        .orElse(null),
                mine.stream()
                        .filter(task -> task.getStatus() == HousekeepingTaskStatus.ASSIGNED)
                        .sorted(HousekeepingOrder.waiting(priorityOf))
                        .map(current)
                        .toList(),
                mine.stream()
                        .filter(task -> task.getStatus() != HousekeepingTaskStatus.ASSIGNED)
                        .map(HousekeepingTask::getSeq)
                        .filter(Objects::nonNull)
                        .mapToInt(Short::intValue)
                        .max()
                        .orElse(0));
    }

    record Cleaning(List<CleaningJob> jobs, List<StaffQueue> staff) {
    }
}
