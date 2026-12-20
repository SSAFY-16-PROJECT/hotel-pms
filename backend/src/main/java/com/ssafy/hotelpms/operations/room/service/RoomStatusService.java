package com.ssafy.hotelpms.operations.room.service;

import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import com.ssafy.hotelpms.operations.housekeeping.service.Housekeepers;
import com.ssafy.hotelpms.operations.housekeeping.service.Housekeepers.Roster;
import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.domain.RoomOutOfOrder;
import com.ssafy.hotelpms.operations.room.domain.RoomStatusCode;
import com.ssafy.hotelpms.operations.room.dto.RoomArrival;
import com.ssafy.hotelpms.operations.room.dto.RoomDay;
import com.ssafy.hotelpms.operations.room.dto.RoomResponse.OutOfOrderSummary;
import com.ssafy.hotelpms.operations.room.dto.RoomStatusResponse;
import com.ssafy.hotelpms.operations.room.dto.RoomStatusResponse.Counts;
import com.ssafy.hotelpms.operations.room.dto.RoomStatusResponse.RoomTile;
import com.ssafy.hotelpms.operations.room.dto.RoomStatusResponse.StaffItem;
import com.ssafy.hotelpms.operations.room.dto.RoomStatusResponse.TaskItem;
import com.ssafy.hotelpms.operations.room.dto.RoomStayer;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// ROM-01 객실 상태(OP-50)
@Service
@RequiredArgsConstructor
public class RoomStatusService {

    // 호실마다 열린 작업 하나: 진행 중 → 배정됨 → 미배정
    private static final Comparator<HousekeepingTask> OPEN_TASK_ORDER = Comparator
            .comparing((HousekeepingTask task) -> switch (task.getStatus()) {
                case IN_PROGRESS -> 0;
                case ASSIGNED -> 1;
                default -> 2;
            })
            .thenComparing(HousekeepingTask::getId);

    private final RoomRepository roomRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final RoomDayLookup roomDayLookup;
    private final Housekeepers housekeepers;
    private final HotelSettingService hotelSettingService;

    @Transactional(readOnly = true)
    public RoomStatusResponse findStatus() {
        HotelSettingResponse setting = hotelSettingService.get();
        LocalDate businessDate = setting.currentBusinessDate();
        OffsetDateTime asOf = StayTimes.now().truncatedTo(ChronoUnit.SECONDS);

        List<Room> rooms = roomRepository.findAllByOrderByFloorDescRoomNoAsc().stream()
                .filter(Room::isActive)
                .toList();
        Set<Long> roomIds = rooms.stream().map(Room::getId).collect(Collectors.toSet());
        Map<Long, String> typeCodes = roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, RoomTypeItem::code));
        Map<Long, RoomOutOfOrder> outOfOrders = new HashMap<>();
        roomOutOfOrderRepository.findCurrentOrUpcoming(businessDate)
                .forEach(outOfOrder -> outOfOrders.putIfAbsent(outOfOrder.getRoomId(), outOfOrder));
        List<HousekeepingTask> tasks = housekeepingTaskRepository.findOpenByBusinessDate(businessDate).stream()
                .filter(task -> roomIds.contains(task.getRoomId()))
                .toList();
        Map<Long, HousekeepingTask> taskByRoom = tasks.stream()
                .sorted(OPEN_TASK_ORDER)
                .collect(Collectors.toMap(HousekeepingTask::getRoomId, Function.identity(), (first, next) -> first));
        RoomDay day = roomDayLookup.find(setting);
        Roster roster = housekeepers.load();

        List<RoomTile> tiles = rooms.stream()
                .map(room -> tileOf(room, typeCodes.get(room.getRoomTypeId()), outOfOrders.get(room.getId()),
                        day, taskByRoom.get(room.getId()), roster, businessDate, asOf))
                .toList();
        Counts counts = countsOf(tiles);
        return new RoomStatusResponse(businessDate, asOf, tiles.size(), tiles.size() - counts.ooo(), counts,
                (int) tasks.stream().filter(task -> task.getStatus() == HousekeepingTaskStatus.UNASSIGNED).count(),
                roster.active().size(), staffOf(roster, tasks), tiles);
    }

    private static RoomTile tileOf(Room room, String typeCode, RoomOutOfOrder outOfOrder, RoomDay day,
            HousekeepingTask task, Roster roster, LocalDate businessDate, OffsetDateTime asOf) {
        boolean isOutOfOrderToday = outOfOrder != null && !outOfOrder.getStartDate().isAfter(businessDate);
        RoomArrival arrival = day.arrivalOf(room.getId());
        RoomStayer stayer = day.stayerOf(room.getId());
        HkStatus hkStatus = room.getHkStatus();
        boolean isArrivalNotReady = arrival != null && (!hkStatus.isReady() || stayer != null);
        boolean isLateDeparture = stayer != null && stayer.checkOutDate().equals(businessDate)
                && asOf.isAfter(stayer.checkOutDueAt());
        return new RoomTile(room.getId(), room.getRoomNo(), room.getFloor(), room.getRoomTypeId(), typeCode,
                hkStatus.name(), RoomStatusCode.of(isOutOfOrderToday, stayer != null, hkStatus).name(),
                room.getFeatures(), room.getMemo(), isArrivalNotReady, isLateDeparture,
                outOfOrder == null ? null : OutOfOrderSummary.from(outOfOrder), arrival, stayer,
                task == null ? null : new TaskItem(task.getId(), task.getTaskType().name(), task.getStatus().name(),
                        task.getAssigneeId(), roster.nameOf(task.getAssigneeId()), task.getStartedAt()));
    }

    private static Counts countsOf(List<RoomTile> tiles) {
        Map<String, Long> byCode = tiles.stream()
                .collect(Collectors.groupingBy(RoomTile::statusCode, Collectors.counting()));
        int needsCleaning = (int) tiles.stream()
                .filter(tile -> !RoomStatusCode.OOO.name().equals(tile.statusCode()))
                .filter(tile -> !HkStatus.valueOf(tile.hkStatus()).isReady())
                .count();
        return new Counts(tiles.size(),
                (int) tiles.stream().filter(RoomTile::arrivalNotReady).count(),
                (int) tiles.stream().filter(RoomTile::lateDeparture).count(),
                needsCleaning,
                countOf(byCode, RoomStatusCode.OOO),
                countOf(byCode, RoomStatusCode.VI), countOf(byCode, RoomStatusCode.VC),
                countOf(byCode, RoomStatusCode.VD), countOf(byCode, RoomStatusCode.OC),
                countOf(byCode, RoomStatusCode.OD), countOf(byCode, RoomStatusCode.OOO));
    }

    private static int countOf(Map<String, Long> byCode, RoomStatusCode code) {
        return byCode.getOrDefault(code.name(), 0L).intValue();
    }

    // 남은 청소: 배정됨·진행 중
    private static List<StaffItem> staffOf(Roster roster, List<HousekeepingTask> tasks) {
        Map<Long, Long> remaining = tasks.stream()
                .filter(task -> task.getStatus() == HousekeepingTaskStatus.ASSIGNED
                        || task.getStatus() == HousekeepingTaskStatus.IN_PROGRESS)
                .collect(Collectors.groupingBy(HousekeepingTask::getAssigneeId, Collectors.counting()));
        return roster.active().stream()
                .map(user -> new StaffItem(user.getId(), user.getName(),
                        remaining.getOrDefault(user.getId(), 0L).intValue()))
                .toList();
    }
}
