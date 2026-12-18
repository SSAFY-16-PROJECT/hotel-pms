package com.ssafy.hotelpms.operations.nightaudit.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.operations.nightaudit.repository.NightAuditRunRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 일 마감 중 막기: 직원이 직접 하는 체크인·체크아웃·폴리오 입력만(BR-19, D-51)
@Component
@RequiredArgsConstructor
public class NightAuditGuard {

    private final NightAuditRunRepository nightAuditRunRepository;
    private final HotelSettingService hotelSettingService;

    // 별도 트랜잭션: 확인용 잠금을 바로 풀어 일 마감의 NOWAIT와 겹치지 않게
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void checkNotRunning() {
        if (isLocked()) {
            throw new CustomException(CommonErrorCode.NIGHT_AUDIT_RUNNING);
        }
    }

    // 화면 표시용(OP-05 nightAuditRunning)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean isRunning() {
        return isLocked();
    }

    private boolean isLocked() {
        return nightAuditRunRepository.isLockedByRun(hotelSettingService.get().currentBusinessDate());
    }
}
