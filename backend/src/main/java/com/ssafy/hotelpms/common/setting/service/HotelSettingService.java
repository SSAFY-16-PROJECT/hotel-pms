package com.ssafy.hotelpms.common.setting.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.domain.HotelSetting;
import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.dto.UpdateHotelSettingRequest;
import com.ssafy.hotelpms.common.setting.repository.HotelSettingRepository;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HotelSettingService {

    private static final String AUDIT_TARGET = "HOTEL_SETTING";

    private final HotelSettingRepository hotelSettingRepository;
    private final AuditLogService auditLogService;

    public HotelSettingService(HotelSettingRepository hotelSettingRepository, AuditLogService auditLogService) {
        this.hotelSettingRepository = hotelSettingRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public HotelSettingResponse get() {
        return HotelSettingResponse.from(find());
    }

    @Transactional
    public HotelSettingResponse update(long actorId, UpdateHotelSettingRequest request) {
        HotelSetting setting = find();
        if (setting.getVersion() != request.version()) {
            throw new CustomException(CommonErrorCode.STALE_VERSION);
        }
        HotelSettingResponse before = HotelSettingResponse.from(setting);
        setting.update(request.name().strip(), request.checkInTime(), request.checkOutTime(), request.nightAuditTime());
        hotelSettingRepository.flush();
        HotelSettingResponse after = HotelSettingResponse.from(setting);
        auditLogService.record(new AuditEntry(
                AuditActor.user(actorId), AuditAction.UPDATE, AUDIT_TARGET, HotelSetting.ID, before, after, null));
        return after;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public LocalDate advanceBusinessDate(LocalDate closingDate, AuditActor actor) {
        LocalDate nextDate = closingDate.plusDays(1);
        if (hotelSettingRepository.advanceBusinessDate(closingDate, nextDate) == 0) {
            throw new IllegalStateException("현재 영업일이 아닙니다: " + closingDate);
        }
        auditLogService.record(new AuditEntry(actor, AuditAction.UPDATE, AUDIT_TARGET, HotelSetting.ID,
                Map.of("currentBusinessDate", closingDate), Map.of("currentBusinessDate", nextDate), null));
        return nextDate;
    }

    private HotelSetting find() {
        return hotelSettingRepository.findById(HotelSetting.ID)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
    }
}
