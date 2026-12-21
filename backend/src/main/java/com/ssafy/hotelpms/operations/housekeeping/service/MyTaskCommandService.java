package com.ssafy.hotelpms.operations.housekeeping.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTask;
import com.ssafy.hotelpms.operations.housekeeping.domain.HousekeepingTaskStatus;
import com.ssafy.hotelpms.operations.housekeeping.domain.SkipReason;
import com.ssafy.hotelpms.operations.housekeeping.dto.MyTaskChangeResponse;
import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import com.ssafy.hotelpms.operations.room.domain.HkStatus;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// HKM-01 청소 시작·완료·건너뛰기(OP-61~63). 버전 대신 상태 조건으로 검사
@Service
@RequiredArgsConstructor
public class MyTaskCommandService {

    private static final String PER_PERSON_INDEX = "hk_one_in_progress_per_person";

    private final HousekeepingTaskRepository housekeepingTaskRepository;
    private final RoomRepository roomRepository;
    private final HotelSettingService hotelSettingService;

    @Transactional
    public MyTaskChangeResponse start(long userId, long taskId) {
        Locked locked = lock(userId, taskId, Set.of(HousekeepingTaskStatus.ASSIGNED));
        if (housekeepingTaskRepository.existsByAssigneeIdAndStatus(userId, HousekeepingTaskStatus.IN_PROGRESS)) {
            throw new CustomException(OperationsErrorCode.MY_TASK_IN_PROGRESS);
        }
        if (housekeepingTaskRepository.existsByRoomIdAndStatus(locked.room().getId(),
                HousekeepingTaskStatus.IN_PROGRESS)) {
            throw new CustomException(OperationsErrorCode.HK_IN_PROGRESS_EXISTS);
        }
        locked.task().start(StayTimes.now());
        locked.room().changeHkStatus(HkStatus.CLEANING);
        flushInProgress();
        return responseOf(locked);
    }

    @Transactional
    public MyTaskChangeResponse finish(long userId, long taskId) {
        Locked locked = lock(userId, taskId, Set.of(HousekeepingTaskStatus.IN_PROGRESS));
        locked.task().finish(StayTimes.now());
        locked.room().changeHkStatus(HkStatus.CLEAN);
        return responseOf(locked);
    }

    // 호실은 청소 필요로 남음. 하던 청소를 그만두면 청소 중 → 청소 필요
    @Transactional
    public MyTaskChangeResponse skip(long userId, long taskId, SkipReason reason) {
        Locked locked = lock(userId, taskId,
                Set.of(HousekeepingTaskStatus.ASSIGNED, HousekeepingTaskStatus.IN_PROGRESS));
        boolean wasInProgress = locked.task().getStatus() == HousekeepingTaskStatus.IN_PROGRESS;
        locked.task().skip(reason, StayTimes.now());
        if (wasInProgress && locked.room().getHkStatus() == HkStatus.CLEANING) {
            locked.room().changeHkStatus(HkStatus.DIRTY);
        }
        return responseOf(locked);
    }

    // 잠금 순서: 호실 → 작업(관리자 청소 상태 변경과 같음)
    private Locked lock(long userId, long taskId, Set<HousekeepingTaskStatus> allowed) {
        HousekeepingTask found = housekeepingTaskRepository.findById(taskId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        Room room = roomRepository.findByIdForUpdate(found.getRoomId())
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        HousekeepingTask task = housekeepingTaskRepository.findByIdForUpdate(taskId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (task.getAssigneeId() == null || task.getAssigneeId() != userId) {
            throw new CustomException(OperationsErrorCode.NOT_MY_TASK);
        }
        if (!task.getBusinessDate().equals(hotelSettingService.get().currentBusinessDate())
                || !allowed.contains(task.getStatus())) {
            throw new CustomException(OperationsErrorCode.HK_TASK_CHANGED);
        }
        return new Locked(task, room);
    }

    // 같은 사람·같은 호실이 동시에 시작하면 부분 유니크 인덱스가 막음
    private void flushInProgress() {
        try {
            housekeepingTaskRepository.flush();
        } catch (DataIntegrityViolationException e) {
            String message = e.getMostSpecificCause().getMessage();
            throw new CustomException(message != null && message.contains(PER_PERSON_INDEX)
                    ? OperationsErrorCode.MY_TASK_IN_PROGRESS
                    : OperationsErrorCode.HK_IN_PROGRESS_EXISTS);
        }
    }

    private static MyTaskChangeResponse responseOf(Locked locked) {
        HousekeepingTask task = locked.task();
        Room room = locked.room();
        return new MyTaskChangeResponse(task.getId(), task.getStatus().name(), task.getStartedAt(), task.getDoneAt(),
                task.getSkipReason() == null ? null : task.getSkipReason().name(), room.getId(), room.getRoomNo(),
                room.getHkStatus().name());
    }

    private record Locked(HousekeepingTask task, Room room) {
    }
}
