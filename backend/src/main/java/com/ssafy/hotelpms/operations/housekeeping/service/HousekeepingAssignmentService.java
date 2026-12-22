package com.ssafy.hotelpms.operations.housekeeping.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingOrder;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingPriority;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import com.ssafy.hotelpms.operations.housekeeping.dto.AssignTaskCommand;
import com.ssafy.hotelpms.operations.housekeeping.dto.AssignTaskResponse;
import com.ssafy.hotelpms.operations.housekeeping.dto.TaskAssignmentRequest;
import com.ssafy.hotelpms.operations.housekeeping.dto.TaskAssignmentResponse;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import com.ssafy.hotelpms.operations.housekeeping.service.Housekeepers.Roster;
import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.dto.RoomArrival;
import com.ssafy.hotelpms.operations.room.dto.RoomDay;
import com.ssafy.hotelpms.operations.room.repository.RoomOutOfOrderRepository;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import com.ssafy.hotelpms.operations.room.service.RoomDayLookup;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class HousekeepingAssignmentService {

    private static final String AUDIT_TARGET = "HOUSEKEEPING_TASK";

    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final RoomRepository roomRepository;
    private final RoomOutOfOrderRepository roomOutOfOrderRepository;
    private final RoomDayLookup roomDayLookup;
    private final HousekeepingTaskQueryService housekeepingTaskQueryService;
    private final Housekeepers housekeepers;
    private final HotelSettingService hotelSettingService;
    private final AuditLogService auditLogService;

    @Transactional
    public TaskAssignmentResponse save(long actorId, List<TaskAssignmentRequest> requests) {
        Set<Long> taskIds = requests.stream().map(TaskAssignmentRequest::taskId).collect(Collectors.toSet());
        if (taskIds.size() != requests.size()) {
            throw new CustomException(CommonErrorCode.INVALID_INPUT);
        }
        HotelSettingResponse setting = hotelSettingService.get();
        LocalDate businessDate = setting.currentBusinessDate();
        Roster roster = housekeepers.load();
        Set<Long> housekeeperIds = roster.active().stream().map(AppUser::getId).collect(Collectors.toSet());

        Map<Long, HousekeepingTask> tasks = housekeepingTaskRepository.findAllByIdForUpdate(taskIds).stream()
                .collect(Collectors.toMap(HousekeepingTask::getId, Function.identity()));
        if (tasks.size() != taskIds.size()) {
            throw new CustomException(CommonErrorCode.NOT_FOUND);
        }
        for (TaskAssignmentRequest request : requests) {
            HousekeepingTask task = tasks.get(request.taskId());
            check(task, request, businessDate, roster);
            if (request.assigneeId() != null && !housekeeperIds.contains(request.assigneeId())) {
                throw new CustomException(OperationsErrorCode.NOT_HOUSEKEEPER);
            }
            Map<String, Object> before = auditFields(task);
            task.assign(request.assigneeId(), request.seq() == null ? null : request.seq().shortValue());
            auditLogService.record(new AuditEntry(AuditActor.user(actorId), AuditAction.UPDATE, AUDIT_TARGET,
                    task.getId(), before, auditFields(task), null));
        }
        housekeepingTaskRepository.flush();

        List<HousekeepingTask> saved = requests.stream().map(request -> tasks.get(request.taskId())).toList();
        return new TaskAssignmentResponse(saved.size(),
                housekeepingTaskQueryService.rowsOf(saved, businessDate, setting, roster));
    }

    @Transactional
    public AssignTaskResponse assign(AssignTaskCommand command) {
        HotelSettingResponse setting = hotelSettingService.get();
        LocalDate businessDate = setting.currentBusinessDate();
        Roster roster = housekeepers.load();
        if (roster.active().stream().noneMatch(user -> user.getId() == command.assigneeId())) {
            throw new CustomException(OperationsErrorCode.NOT_HOUSEKEEPER);
        }
        long roomId = housekeepingTaskRepository.findById(command.taskId())
                .map(HousekeepingTask::getRoomId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        Room room = roomRepository.findByIdForUpdate(roomId).orElseThrow();
        List<HousekeepingTask> tasks = housekeepingTaskRepository.findWithAssigneeTasksForUpdate(command.taskId(),
                businessDate, command.assigneeId());
        HousekeepingTask target = tasks.stream()
                .filter(task -> task.getId() == command.taskId())
                .findFirst()
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (!target.getBusinessDate().equals(businessDate)
                || target.getStatus() != HousekeepingTaskStatus.UNASSIGNED) {
            throw new CustomException(OperationsErrorCode.HK_TASK_CHANGED);
        }
        checkNeedsCleaning(room, businessDate);

        List<HousekeepingTask> mine = tasks.stream().filter(task -> task != target).toList();
        place(target, mine, command, setting);
        housekeepingTaskRepository.flush();
        return new AssignTaskResponse(room.getRoomNo(), roster.nameOf(command.assigneeId()), target.getSeq());
    }

    private void checkNeedsCleaning(Room room, LocalDate businessDate) {
        if (!room.isActive()) {
            throw new CustomException(OperationsErrorCode.ROOM_INACTIVE,
                    room.getRoomNo() + "호는 사용하지 않는 호실입니다.");
        }
        if (roomOutOfOrderRepository.findFirstOverlapping(room.getId(), businessDate, businessDate).isPresent()) {
            throw new CustomException(OperationsErrorCode.ROOM_OUT_OF_ORDER,
                    room.getRoomNo() + "호는 고장 처리된 호실입니다.");
        }
        if (room.getHkStatus() != HkStatus.DIRTY) {
            throw new CustomException(OperationsErrorCode.HK_TASK_CHANGED,
                    room.getRoomNo() + "호는 지금 청소가 필요한 상태가 아닙니다.");
        }
    }

    private void place(HousekeepingTask target, List<HousekeepingTask> mine, AssignTaskCommand command,
            HotelSettingResponse setting) {
        RoomDay day = roomDayLookup.find(setting);
        OffsetDateTime checkInAt = StayTimes.at(setting.currentBusinessDate(), setting.checkInTime());
        Function<HousekeepingTask, HousekeepingPriority> priorityOf = task -> {
            RoomArrival arrival = day.arrivalOf(task.getRoomId());
            return HousekeepingPriority.of(task.getTaskType(), arrival == null ? null : arrival.arrivalAt(),
                    checkInAt);
        };
        List<HousekeepingTask> queue = mine.stream()
                .filter(task -> task.getStatus() == HousekeepingTaskStatus.ASSIGNED)
                .sorted(HousekeepingOrder.waiting(priorityOf))
                .collect(Collectors.toCollection(ArrayList::new));
        queue.add(HousekeepingOrder.insertIndex(queue.stream().map(priorityOf).toList(), priorityOf.apply(target)),
                target);

        int lastStarted = mine.stream()
                .filter(task -> task.getStatus() != HousekeepingTaskStatus.ASSIGNED && task.getSeq() != null)
                .mapToInt(HousekeepingTask::getSeq)
                .max()
                .orElse(0);
        List<Integer> seqs = HousekeepingOrder.seqs(queue.stream()
                .map(task -> task == target || task.getSeq() == null ? null : task.getSeq().intValue())
                .toList(), lastStarted);
        for (int i = 0; i < queue.size(); i++) {
            HousekeepingTask task = queue.get(i);
            short seq = seqs.get(i).shortValue();
            if (task != target && task.getSeq() != null && task.getSeq() == seq) {
                continue;
            }
            Map<String, Object> before = auditFields(task);
            if (task == target) {
                task.assignByProposal(command.assigneeId(), seq, command.aiProposalId());
            } else {
                task.changeSeq(seq);
            }
            auditLogService.record(new AuditEntry(AuditActor.user(command.actorId()), AuditAction.UPDATE,
                    AUDIT_TARGET, task.getId(), before, auditFields(task), command.reason()));
        }
    }

    private void check(HousekeepingTask task, TaskAssignmentRequest request, LocalDate businessDate, Roster roster) {
        if (!task.getBusinessDate().equals(businessDate)) {
            throw new CustomException(OperationsErrorCode.HK_TASK_CHANGED);
        }
        if (task.getStatus() == HousekeepingTaskStatus.IN_PROGRESS) {
            String roomNo = roomRepository.findById(task.getRoomId()).map(Room::getRoomNo).orElse("");
            String name = roster.nameOf(task.getAssigneeId());
            throw new CustomException(OperationsErrorCode.HK_TASK_STARTED,
                    "%s%s %s 청소를 시작해 바꿀 수 없습니다".formatted(name, subjectParticle(name), roomNo));
        }
        if (!task.isOpen()) {
            throw new CustomException(OperationsErrorCode.HK_TASK_CHANGED);
        }
        if (task.getVersion() != request.version()) {
            throw new CustomException(CommonErrorCode.STALE_VERSION);
        }
    }

    private static String subjectParticle(String name) {
        if (name == null || name.isEmpty()) {
            return "이";
        }
        char last = name.charAt(name.length() - 1);
        if (last < '가' || last > '힣') {
            return "이";
        }
        return (last - '가') % 28 == 0 ? "가" : "이";
    }

    private static Map<String, Object> auditFields(HousekeepingTask task) {
        Map<String, Object> fields = new HashMap<>();
        fields.put("assigneeId", task.getAssigneeId());
        fields.put("seq", task.getSeq());
        fields.put("status", task.getStatus().name());
        return fields;
    }
}
