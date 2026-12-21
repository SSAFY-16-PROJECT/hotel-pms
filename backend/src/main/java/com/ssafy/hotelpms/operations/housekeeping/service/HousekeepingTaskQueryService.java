package com.ssafy.hotelpms.operations.housekeeping.service;

import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingPriority;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingTaskListResponse;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingTaskListResponse.Counts;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingTaskListResponse.StaffSummary;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingTaskRow;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import com.ssafy.hotelpms.operations.housekeeping.service.Housekeepers.Roster;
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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// ROM-02 청소 작업 목록(OP-58)
@Service
@RequiredArgsConstructor
public class HousekeepingTaskQueryService {

    private static final Comparator<HousekeepingTaskRow> ROW_ORDER = Comparator
            .comparing(HousekeepingTaskRow::priority, HousekeepingPriority.ORDER)
            .thenComparing(HousekeepingTaskRow::roomNo);

    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final RoomRepository roomRepository;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final RoomDayLookup roomDayLookup;
    private final Housekeepers housekeepers;
    private final HotelSettingService hotelSettingService;

    @Transactional(readOnly = true)
    public HousekeepingTaskListResponse findTasks(LocalDate requestedDate) {
        HotelSettingResponse setting = hotelSettingService.get();
        LocalDate businessDate = setting.currentBusinessDate();
        LocalDate date = requestedDate == null ? businessDate : requestedDate;
        Roster roster = housekeepers.load();
        List<HousekeepingTaskRow> rows = rowsOf(housekeepingTaskRepository.findByBusinessDate(date), date,
                setting, roster);
        return new HousekeepingTaskListResponse(businessDate, date, date.equals(businessDate), countsOf(rows),
                rows, staffOf(roster, rows));
    }

    // 정렬: 우선순위 → 도착 일시 → 호실 번호
    @Transactional(readOnly = true)
    public List<HousekeepingTaskRow> rowsOf(List<HousekeepingTask> tasks, LocalDate date,
            HotelSettingResponse setting, Roster roster) {
        if (tasks.isEmpty()) {
            return List.of();
        }
        Map<Long, Room> rooms = roomRepository.findAllById(
                        tasks.stream().map(HousekeepingTask::getRoomId).distinct().toList()).stream()
                .collect(Collectors.toMap(Room::getId, Function.identity()));
        Map<Long, String> typeCodes = roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, RoomTypeItem::code));
        RoomDay day = roomDayLookup.find(date, setting);
        OffsetDateTime checkInAt = StayTimes.at(date, setting.checkInTime());
        return tasks.stream()
                .map(task -> rowOf(task, rooms.get(task.getRoomId()), typeCodes, day.arrivalOf(task.getRoomId()),
                        checkInAt, roster))
                .sorted(ROW_ORDER)
                .toList();
    }

    private static HousekeepingTaskRow rowOf(HousekeepingTask task, Room room, Map<Long, String> typeCodes,
            RoomArrival arrival, OffsetDateTime checkInAt, Roster roster) {
        return new HousekeepingTaskRow(task.getId(), room.getId(), room.getRoomNo(), room.getFloor(),
                typeCodes.get(room.getRoomTypeId()), task.getTaskType().name(), task.getStatus().name(),
                task.getAssigneeId(), roster.nameOf(task.getAssigneeId()),
                task.getSeq() == null ? null : task.getSeq().intValue(), task.getStartedAt(), task.getDoneAt(),
                task.getSkipReason() == null ? null : task.getSkipReason().name(),
                HousekeepingPriority.of(task.getTaskType(), arrival == null ? null : arrival.arrivalAt(), checkInAt),
                task.getAiProposalId(), task.getVersion());
    }

    private static Counts countsOf(List<HousekeepingTaskRow> rows) {
        Map<String, Long> byStatus = rows.stream()
                .collect(Collectors.groupingBy(HousekeepingTaskRow::status, Collectors.counting()));
        return new Counts(rows.size(),
                countOf(byStatus, HousekeepingTaskStatus.UNASSIGNED),
                countOf(byStatus, HousekeepingTaskStatus.ASSIGNED),
                countOf(byStatus, HousekeepingTaskStatus.IN_PROGRESS),
                countOf(byStatus, HousekeepingTaskStatus.DONE) + countOf(byStatus, HousekeepingTaskStatus.SKIPPED));
    }

    private static int countOf(Map<String, Long> byStatus, HousekeepingTaskStatus status) {
        return byStatus.getOrDefault(status.name(), 0L).intValue();
    }

    private static List<StaffSummary> staffOf(Roster roster, List<HousekeepingTaskRow> rows) {
        Map<Long, List<HousekeepingTaskRow>> byAssignee = rows.stream()
                .filter(row -> row.assigneeId() != null)
                .collect(Collectors.groupingBy(HousekeepingTaskRow::assigneeId));
        return roster.active().stream()
                .map(user -> {
                    List<HousekeepingTaskRow> mine = byAssignee.getOrDefault(user.getId(), List.of());
                    int remaining = (int) mine.stream()
                            .filter(row -> HousekeepingTaskStatus.ASSIGNED.name().equals(row.status())
                                    || HousekeepingTaskStatus.IN_PROGRESS.name().equals(row.status()))
                            .count();
                    List<Integer> floors = mine.stream().map(HousekeepingTaskRow::floor).distinct().sorted().toList();
                    return new StaffSummary(user.getId(), user.getLoginId(), user.getName(), mine.size(), remaining,
                            floors);
                })
                .toList();
    }
}
