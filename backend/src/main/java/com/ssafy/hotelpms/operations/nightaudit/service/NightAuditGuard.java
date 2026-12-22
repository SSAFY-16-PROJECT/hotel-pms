package com.ssafy.hotelpms.operations.nightaudit.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.operations.nightaudit.repository.NightAuditRunRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class NightAuditGuard {

    private final NightAuditRunRepository nightAuditRunRepository;
    private final HotelSettingService hotelSettingService;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void checkNotRunning() {
        if (isLocked()) {
            throw new CustomException(CommonErrorCode.NIGHT_AUDIT_RUNNING);
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean isRunning() {
        return isLocked();
    }

    private boolean isLocked() {
        return nightAuditRunRepository.isLockedByRun(hotelSettingService.get().currentBusinessDate());
    }
}
