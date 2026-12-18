package com.ssafy.hotelpms.sales.rate.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.inventory.service.TargetDates;
import com.ssafy.hotelpms.sales.rate.domain.RateBulkMethod;
import com.ssafy.hotelpms.sales.rate.domain.RatePlan;
import com.ssafy.hotelpms.sales.rate.dto.RateBulkPreviewResponse;
import com.ssafy.hotelpms.sales.rate.dto.RateBulkPreviewResponse.Row;
import com.ssafy.hotelpms.sales.rate.dto.RateBulkRequest;
import com.ssafy.hotelpms.sales.rate.dto.RateBulkResponse;
import com.ssafy.hotelpms.sales.rate.repository.DailyRateJdbcRepository;
import com.ssafy.hotelpms.sales.rate.repository.DailyRateJdbcRepository.RateRow;
import com.ssafy.hotelpms.sales.rate.repository.RatePlanRepository;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
public class RateBulkService {

    private static final String AUDIT_TARGET = "DAILY_RATE";

    private final RoomTypeRepository roomTypeRepository;
    private final RatePlanRepository ratePlanRepository;
    private final DailyRateJdbcRepository dailyRateJdbcRepository;
    private final HotelSettingService hotelSettingService;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public RateBulkPreviewResponse preview(RateBulkRequest request) {
        Plan plan = plan(request, false);
        return new RateBulkPreviewResponse(plan.rows(), plan.rows().size(), plan.skippedPastDates());
    }

    @Transactional
    public RateBulkResponse apply(long actorId, RateBulkRequest request) {
        Plan plan = plan(request, true);
        List<Row> rows = plan.rows();
        if (!rows.isEmpty()) {
            dailyRateJdbcRepository.updateAmounts(request.roomTypeId(),
                    rows.stream().map(row -> new RateRow(row.date(), row.ratePlanId(), row.newAmount())).toList(),
                    actorId);
            auditLogService.record(new AuditEntry(AuditActor.user(actorId), AuditAction.UPDATE, AUDIT_TARGET,
                    request.roomTypeId(),
                    Map.of("rates", auditRates(rows, Row::currentAmount)),
                    Map.of("rates", auditRates(rows, Row::newAmount)),
                    null));
        }
        return new RateBulkResponse(rows.size(), plan.skippedPastDates());
    }

    private Plan plan(RateBulkRequest request, boolean lock) {
        checkValue(request);
        long roomTypeId = request.roomTypeId();
        if (!roomTypeRepository.existsById(roomTypeId)) {
            throw new CustomException(CommonErrorCode.NOT_FOUND);
        }
        List<RatePlan> plans = targetPlans(request.ratePlanIds());
        TargetDates target = TargetDates.select(request.from(), request.to(), request.weekdays(),
                hotelSettingService.get().currentBusinessDate());
        List<Long> planIds = plans.stream().map(RatePlan::getId).toList();

        List<RateRow> current = lock
                ? dailyRateJdbcRepository.lockRates(roomTypeId, planIds, target.dates())
                : dailyRateJdbcRepository.findRates(roomTypeId, planIds, target.dates());
        checkAllRatesExist(current, planIds, target.dates());

        Map<Long, String> planNames = plans.stream().collect(Collectors.toMap(RatePlan::getId, RatePlan::getNameKo));
        Map<Long, Integer> planOrder = new LinkedHashMap<>();
        planIds.forEach(id -> planOrder.put(id, planOrder.size()));
        List<Row> rows = new ArrayList<>();
        Set<LocalDate> notPositive = new HashSet<>();
        for (RateRow row : current) {
            long newAmount = request.method().apply(row.amount(), request.amount(), request.rate());
            if (newAmount <= 0) {
                notPositive.add(row.date());
            } else if (newAmount != row.amount()) {
                rows.add(new Row(row.date(), row.ratePlanId(), planNames.get(row.ratePlanId()), row.amount(), newAmount));
            }
        }
        if (!notPositive.isEmpty()) {
            SalesErrorCode errorCode = SalesErrorCode.RATE_NOT_POSITIVE;
            throw new CustomException(errorCode, errorCode.getMessage(),
                    Map.of("dates", notPositive.stream().sorted().toList()));
        }
        rows.sort((a, b) -> a.date().equals(b.date())
                ? Integer.compare(planOrder.get(a.ratePlanId()), planOrder.get(b.ratePlanId()))
                : a.date().compareTo(b.date()));
        return new Plan(List.copyOf(rows), target.skippedPastDates());
    }

    private static void checkValue(RateBulkRequest request) {
        RateBulkMethod method = request.method();
        if (method == RateBulkMethod.PERCENT && request.rate() == null) {
            throw invalidField("rate", "비율을 입력하십시오");
        }
        if (method != RateBulkMethod.PERCENT && request.amount() == null) {
            throw invalidField("amount", "금액을 입력하십시오");
        }
    }

    private List<RatePlan> targetPlans(List<Long> ratePlanIds) {
        List<RatePlan> all = ratePlanRepository.findAllByOrderByIdAsc();
        if (ratePlanIds == null || ratePlanIds.isEmpty()) {
            return all;
        }
        Set<Long> wanted = Set.copyOf(ratePlanIds);
        List<RatePlan> plans = all.stream().filter(plan -> wanted.contains(plan.getId())).toList();
        if (plans.size() != wanted.size()) {
            throw new CustomException(CommonErrorCode.NOT_FOUND);
        }
        return plans;
    }

    private static void checkAllRatesExist(List<RateRow> rows, List<Long> planIds, List<LocalDate> dates) {
        Map<LocalDate, Long> countByDate = rows.stream()
                .collect(Collectors.groupingBy(RateRow::date, Collectors.counting()));
        List<LocalDate> missing = dates.stream()
                .filter(date -> countByDate.getOrDefault(date, 0L) < planIds.size())
                .toList();
        if (!missing.isEmpty()) {
            throw TargetDates.outOfInventoryRange(missing);
        }
    }

    private static List<Map<String, Object>> auditRates(List<Row> rows, Function<Row, Long> amount) {
        return rows.stream()
                .map(row -> {
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("date", row.date().toString());
                    entry.put("ratePlanId", row.ratePlanId());
                    entry.put("amount", amount.apply(row));
                    return entry;
                })
                .toList();
    }

    private static CustomException invalidField(String field, String message) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return new CustomException(errorCode, errorCode.getMessage(), List.of(new FieldErrorResponse(field, message)));
    }

    private record Plan(List<Row> rows, List<LocalDate> skippedPastDates) {
    }
}
