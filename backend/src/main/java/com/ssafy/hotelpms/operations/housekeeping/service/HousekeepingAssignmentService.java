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
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import com.ssafy.hotelpms.operations.housekeeping.dto.TaskAssignmentRequest;
import com.ssafy.hotelpms.operations.housekeeping.dto.TaskAssignmentResponse;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import com.ssafy.hotelpms.operations.housekeeping.service.Housekeepers.Roster;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// ROM-02 청소 배정 저장(OP-59). 전부 아니면 전부
@Service
@RequiredArgsConstructor
public class HousekeepingAssignmentService {

    private static final String AUDIT_TARGET = "HOUSEKEEPING_TASK";

    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final RoomRepository roomRepository;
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

    // 시작한 작업은 버전보다 먼저 알려야 누가 시작했는지 보임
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

    // 받침이 있으면 '이', 없으면 '가'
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
