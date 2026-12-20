package com.ssafy.hotelpms.operations.room.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskType;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.dto.ChangeHkStatusRequest;
import com.ssafy.hotelpms.operations.room.dto.HkStatusResponse;
import com.ssafy.hotelpms.operations.room.dto.HkStatusResponse.TaskChange;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// ROM-P02 관리자 청소 상태 변경(OP-51)
@Service
@RequiredArgsConstructor
public class HkStatusService {

    private static final String AUDIT_TARGET = "ROOM";

    private static final Map<HkStatus, Set<HkStatus>> TRANSITIONS = Map.of(
            HkStatus.DIRTY, Set.of(HkStatus.CLEANING),
            HkStatus.CLEANING, Set.of(HkStatus.CLEAN),
            HkStatus.CLEAN, Set.of(HkStatus.INSPECTED, HkStatus.DIRTY),
            HkStatus.INSPECTED, Set.of());

    private final RoomRepository roomRepository;
    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final HotelSettingService hotelSettingService;
    private final AuditLogService auditLogService;

    @Transactional
    public HkStatusResponse change(long actorId, long roomId, ChangeHkStatusRequest request) {
        String reason = request.reason() == null || request.reason().isBlank() ? null : request.reason().strip();
        if (request.to() == HkStatus.DIRTY && reason == null) {
            throw RoomInputErrors.invalidField("reason", "반려 사유를 입력하십시오");
        }
        Room room = roomRepository.findByIdForUpdate(roomId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        HkStatus from = room.getHkStatus();
        if (!TRANSITIONS.get(from).contains(request.to())) {
            throw new CustomException(OperationsErrorCode.HK_TRANSITION_NOT_ALLOWED);
        }

        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        List<HousekeepingTask> tasks = housekeepingTaskRepository.findByRoomForUpdate(roomId, businessDate);
        OffsetDateTime now = StayTimes.now();
        Optional<HousekeepingTask> changed = switch (request.to()) {
            case CLEANING -> start(tasks, now);
            case CLEAN -> finish(tasks, now);
            default -> Optional.empty();
        };
        room.changeHkStatus(request.to());

        auditLogService.record(new AuditEntry(AuditActor.user(actorId), AuditAction.STATUS_CHANGE, AUDIT_TARGET,
                roomId, Map.of("hkStatus", from.name()), Map.of("hkStatus", request.to().name()), reason));
        return new HkStatusResponse(room.getId(), room.getRoomNo(), room.getHkStatus().name(),
                changed.map(task -> new TaskChange(task.getId(), task.getStatus().name())).orElse(null));
    }

    // 담당자가 있는 작업 하나, 퇴실 정비 먼저. 없으면 호실만
    private Optional<HousekeepingTask> start(List<HousekeepingTask> tasks, OffsetDateTime now) {
        Optional<HousekeepingTask> target = tasks.stream()
                .filter(task -> task.getStatus() == HousekeepingTaskStatus.ASSIGNED)
                .min(Comparator.comparing((HousekeepingTask task) -> task.getTaskType() != HousekeepingTaskType.CHECKOUT)
                        .thenComparing(HousekeepingTask::getId));
        if (target.isEmpty()) {
            return target;
        }
        HousekeepingTask task = target.get();
        if (housekeepingTaskRepository.existsByRoomIdAndStatus(task.getRoomId(), HousekeepingTaskStatus.IN_PROGRESS)
                || housekeepingTaskRepository.existsByAssigneeIdAndStatus(task.getAssigneeId(),
                        HousekeepingTaskStatus.IN_PROGRESS)) {
            throw new CustomException(OperationsErrorCode.HK_IN_PROGRESS_EXISTS);
        }
        task.start(now);
        flushInProgress();
        return target;
    }

    private static Optional<HousekeepingTask> finish(List<HousekeepingTask> tasks, OffsetDateTime now) {
        Optional<HousekeepingTask> target = tasks.stream()
                .filter(task -> task.getStatus() == HousekeepingTaskStatus.IN_PROGRESS)
                .findFirst();
        target.ifPresent(task -> task.finish(now));
        return target;
    }

    // 같은 직원이 다른 호실을 동시에 시작하면 부분 유니크 인덱스가 막음
    private void flushInProgress() {
        try {
            housekeepingTaskRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new CustomException(OperationsErrorCode.HK_IN_PROGRESS_EXISTS);
        }
    }
}
