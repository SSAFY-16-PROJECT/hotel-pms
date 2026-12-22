package com.ssafy.hotelpms.sales.rate.service;

import com.ssafy.hotelpms.channel.outbound.repository.OutboxJdbcRepository;
import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.rate.domain.RatePlan;
import com.ssafy.hotelpms.sales.rate.dto.CreateRatePlanRequest;
import com.ssafy.hotelpms.sales.rate.dto.RatePlanResponse;
import com.ssafy.hotelpms.sales.rate.dto.UpdateRatePlanRequest;
import com.ssafy.hotelpms.sales.rate.repository.DailyRateJdbcRepository;
import com.ssafy.hotelpms.sales.rate.repository.RatePlanRepository;
import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RatePlanService {

    private static final String AUDIT_TARGET = "RATE_PLAN";
    private static final String CODE_CONSTRAINT = "rate_plan_code_key";

    private final RatePlanRepository ratePlanRepository;
    private final RoomTypeRepository roomTypeRepository;
    private final DailyRateJdbcRepository dailyRateJdbcRepository;
    private final OutboxJdbcRepository outboxJdbcRepository;
    private final HotelSettingService hotelSettingService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public List<RatePlanResponse> findRatePlans() {
        return ratePlanRepository.findAllByOrderByIdAsc().stream()
                .map(RatePlanResponse::from)
                .toList();
    }

    @Transactional
    public RatePlanResponse createRatePlan(long actorId, CreateRatePlanRequest request) {
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        Short freeCancelDays = RatePlanInputs.freeCancelDays(request.cancelPolicy(), request.freeCancelDays());
        List<Long> roomTypeIds = roomTypeRepository.findAllByOrderByRankAsc().stream()
                .map(RoomType::getId)
                .toList();
        Map<Long, Long> baseRates = RatePlanInputs.baseRateAmounts(request.baseRates(), roomTypeIds);
        if (ratePlanRepository.existsByCode(request.code())) {
            throw new CustomException(SalesErrorCode.CODE_DUPLICATE);
        }

        RatePlan plan = saveNew(RatePlan.create(
                request.code(),
                request.nameKo().strip(),
                request.nameEn().strip(),
                request.cancelPolicy(),
                freeCancelDays,
                request.onSale()));

        baseRates.forEach((roomTypeId, amount) ->
                dailyRateJdbcRepository.createRatesOnInventoryDates(roomTypeId, plan.getId(), businessDate, amount));

        Map<String, Object> after = auditFields(plan);
        after.put("baseRates", baseRates);
        auditLogService.record(new AuditEntry(
                AuditActor.user(actorId), AuditAction.CREATE, AUDIT_TARGET, plan.getId(), null, after, null));
        return RatePlanResponse.from(plan);
    }

    @Transactional
    public RatePlanResponse updateRatePlan(long actorId, long ratePlanId, UpdateRatePlanRequest request) {
        RatePlan plan = ratePlanRepository.findById(ratePlanId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        Short freeCancelDays = RatePlanInputs.freeCancelDays(request.cancelPolicy(), request.freeCancelDays());

        Map<String, Object> before = auditFields(plan);
        plan.update(
                request.nameKo().strip(),
                request.nameEn().strip(),
                request.cancelPolicy(),
                freeCancelDays,
                request.onSale());

        Map<String, Object> after = auditFields(plan);
        before.keySet().removeIf(key -> Objects.equals(before.get(key), after.get(key)));
        after.keySet().retainAll(before.keySet());
        if (before.containsKey("onSale")) {
            LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
            roomTypeRepository.findAllByOrderByRankAsc().stream()
                    .map(RoomType::getId)
                    .sorted()
                    .forEach(roomTypeId -> outboxJdbcRepository.markAriFrom(roomTypeId, businessDate));
        }
        if (!before.isEmpty()) {
            auditLogService.record(new AuditEntry(
                    AuditActor.user(actorId), AuditAction.UPDATE, AUDIT_TARGET, ratePlanId, before, after, null));
        }
        return RatePlanResponse.from(plan);
    }

    private RatePlan saveNew(RatePlan plan) {
        try {
            return ratePlanRepository.saveAndFlush(plan);
        } catch (DataIntegrityViolationException e) {
            if (e.getCause() instanceof ConstraintViolationException violation
                    && CODE_CONSTRAINT.equals(violation.getConstraintName())) {
                throw new CustomException(SalesErrorCode.CODE_DUPLICATE);
            }
            throw e;
        }
    }

    private Map<String, Object> auditFields(RatePlan plan) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("code", plan.getCode());
        fields.put("nameKo", plan.getNameKo());
        fields.put("nameEn", plan.getNameEn());
        fields.put("cancelPolicy", plan.getCancelPolicy());
        fields.put("freeCancelDays", plan.getFreeCancelDays());
        fields.put("onSale", plan.isOnSale());
        return fields;
    }
}
