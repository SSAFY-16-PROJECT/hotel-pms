package com.ssafy.hotelpms.operations.housekeeping.service;

import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingPriority;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import com.ssafy.hotelpms.operations.housekeeping.dto.MyTaskListResponse;
import com.ssafy.hotelpms.operations.housekeeping.dto.MyTaskListResponse.Arrival;
import com.ssafy.hotelpms.operations.housekeeping.dto.MyTaskListResponse.MyTask;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.dto.RoomArrival;
import com.ssafy.hotelpms.operations.room.dto.RoomDay;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import com.ssafy.hotelpms.operations.room.service.RoomDayLookup;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// HKM-01 내 청소 목록(OP-60)
@Service
@RequiredArgsConstructor
public class MyTaskQueryService {

    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final RoomRepository roomRepository;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final RoomDayLookup roomDayLookup;
    private final HotelSettingService hotelSettingService;

    @Transactional(readOnly = true)
    public MyTaskListResponse findMyTasks(LoginUser user) {
        HotelSettingResponse setting = hotelSettingService.get();
        LocalDate businessDate = setting.currentBusinessDate();
        List<HousekeepingTask> tasks = housekeepingTaskRepository.findByBusinessDateAndAssigneeId(businessDate,
                user.id());
        int remaining = (int) tasks.stream()
                .filter(task -> task.getStatus() == HousekeepingTaskStatus.ASSIGNED
                        || task.getStatus() == HousekeepingTaskStatus.IN_PROGRESS)
                .count();
        if (tasks.isEmpty()) {
            return new MyTaskListResponse(businessDate, user.name(), 0, 0, List.of());
        }

        Map<Long, Room> rooms = roomRepository.findAllById(
                        tasks.stream().map(HousekeepingTask::getRoomId).distinct().toList()).stream()
                .collect(Collectors.toMap(Room::getId, Function.identity()));
        Map<Long, String> typeCodes = roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, RoomTypeItem::code));
        RoomDay day = roomDayLookup.find(setting);
        OffsetDateTime checkInAt = StayTimes.at(businessDate, setting.checkInTime());

        List<MyTask> rows = ordered(tasks, day, checkInAt).stream()
                .map(task -> rowOf(task, rooms.get(task.getRoomId()), typeCodes, day.arrivalOf(task.getRoomId())))
                .toList();
        return new MyTaskListResponse(businessDate, user.name(), tasks.size(), remaining, rows);
    }

    // 진행 중 → 배정됨(순서, 순서가 없으면 뒤에서 계산 우선순위) → 끝난 작업(최근 순)
    private static List<HousekeepingTask> ordered(List<HousekeepingTask> tasks, RoomDay day,
            OffsetDateTime checkInAt) {
        Stream<HousekeepingTask> inProgress = tasks.stream()
                .filter(task -> task.getStatus() == HousekeepingTaskStatus.IN_PROGRESS);
        Stream<HousekeepingTask> assigned = tasks.stream()
                .filter(task -> task.getStatus() == HousekeepingTaskStatus.ASSIGNED)
                .sorted(Comparator.comparing(HousekeepingTask::getSeq, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(task -> priorityOf(task, day, checkInAt), HousekeepingPriority.ORDER)
                        .thenComparing(HousekeepingTask::getId));
        Stream<HousekeepingTask> finished = tasks.stream()
                .filter(task -> !task.isOpen() && task.getStatus() != HousekeepingTaskStatus.IN_PROGRESS)
                .sorted(Comparator.comparing(HousekeepingTask::getDoneAt,
                                Comparator.nullsLast(Comparator.<OffsetDateTime>reverseOrder()))
                        .thenComparing(HousekeepingTask::getId));
        return Stream.of(inProgress, assigned, finished).flatMap(Function.identity()).toList();
    }

    private static HousekeepingPriority priorityOf(HousekeepingTask task, RoomDay day, OffsetDateTime checkInAt) {
        RoomArrival arrival = day.arrivalOf(task.getRoomId());
        return HousekeepingPriority.of(task.getTaskType(), arrival == null ? null : arrival.arrivalAt(), checkInAt);
    }

    private static MyTask rowOf(HousekeepingTask task, Room room, Map<Long, String> typeCodes, RoomArrival arrival) {
        return new MyTask(task.getId(), room.getId(), room.getRoomNo(), typeCodes.get(room.getRoomTypeId()),
                task.getTaskType().name(), task.getStatus().name(),
                task.getSeq() == null ? null : task.getSeq().intValue(), task.getStartedAt(), task.getDoneAt(),
                task.getSkipReason() == null ? null : task.getSkipReason().name(),
                arrival == null ? null : new Arrival(arrival.guestName(), arrival.arrivalAt()),
                lastLine(room.getMemo()));
    }

    private static String lastLine(String memo) {
        if (memo == null || memo.isBlank()) {
            return null;
        }
        String[] lines = memo.strip().split("\n");
        return lines[lines.length - 1].strip();
    }
}
