package com.ssafy.hotelpms.operations.housekeeping.service;

import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 퇴실 정비 생성: 체크아웃(FR-B4-05), 투숙 중 객실 변경(FR-B4-07)
@Service
@RequiredArgsConstructor
public class HousekeepingTaskService {

    private final HousekeepingTaskRepository housekeepingTaskRepository;

    // 같은 날 시작 전 연박 정비는 SUPERSEDED로 닫음. 진행 중이면 그대로 끝내게 둠(FR-B6-04)
    @Transactional
    public void createCheckoutTask(long roomId, LocalDate businessDate) {
        housekeepingTaskRepository.supersedeStayover(roomId, businessDate);
        housekeepingTaskRepository.insertCheckoutIfAbsent(roomId, businessDate);
    }
}
