package com.ssafy.hotelpms.operations.housekeeping.service;

import com.ssafy.hotelpms.operations.housekeeping.repository.HousekeepingTaskRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class HousekeepingTaskService {

    private final HousekeepingTaskRepository housekeepingTaskRepository;

    @Transactional
    public void createCheckoutTask(long roomId, LocalDate businessDate) {
        housekeepingTaskRepository.supersedeStayover(roomId, businessDate);
        housekeepingTaskRepository.insertCheckoutIfAbsent(roomId, businessDate);
    }
}
