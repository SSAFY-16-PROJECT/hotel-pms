package com.ssafy.hotelpms.sales.inventory.service;

import com.ssafy.hotelpms.channel.outbound.repository.OutboxJdbcRepository;
import com.ssafy.hotelpms.channel.outbound.repository.OutboxJdbcRepository.AriState;
import com.ssafy.hotelpms.channel.overbooking.repository.OverbookingCaseJdbcRepository;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.inventory.dto.InventoryCalendarResponse;
import com.ssafy.hotelpms.sales.inventory.dto.InventoryCalendarResponse.Ari;
import com.ssafy.hotelpms.sales.inventory.dto.InventoryCalendarResponse.Day;
import com.ssafy.hotelpms.sales.inventory.dto.InventoryCalendarResponse.RatePlanSummary;
import com.ssafy.hotelpms.sales.inventory.dto.InventoryCalendarResponse.RoomTypeSummary;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.rate.domain.RatePlan;
import com.ssafy.hotelpms.sales.rate.repository.DailyRateJdbcRepository;
import com.ssafy.hotelpms.sales.rate.repository.RatePlanRepository;
import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InventoryCalendarService {

    static final int MAX_DAYS = 31;

    private final RoomTypeRepository roomTypeRepository;
    private final RatePlanRepository ratePlanRepository;
    private final InventoryJdbcRepository inventoryJdbcRepository;
    private final DailyRateJdbcRepository dailyRateJdbcRepository;
    private final OutboxJdbcRepository outboxJdbcRepository;
    private final OverbookingCaseJdbcRepository overbookingCaseJdbcRepository;
    private final HotelSettingService hotelSettingService;

    @Transactional(readOnly = true)
    public InventoryCalendarResponse findCalendar(String typeCode, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
            throw new CustomException(errorCode, errorCode.getMessage(),
                    List.of(new FieldErrorResponse("to", "끝 날짜는 시작 날짜보다 빠를 수 없습니다")));
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new CustomException(SalesErrorCode.RANGE_TOO_LARGE);
        }
        RoomType type = roomTypeRepository.findByCode(typeCode)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        long typeId = type.getId();
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();

        List<RatePlan> plans = ratePlanRepository.findAllByOrderByIdAsc();
        List<Long> planIds = plans.stream().map(RatePlan::getId).toList();
        Map<LocalDate, Map<Long, Long>> amounts = dailyRateJdbcRepository.findAmounts(typeId, from, to);
        Map<LocalDate, Long> caseIds = overbookingCaseJdbcRepository.findOpenCaseIds(typeId, from, to);
        Map<LocalDate, AriState> ariStates = outboxJdbcRepository.findLatestAri(typeId, from, to);

        List<Day> days = inventoryJdbcRepository.findRows(typeId, from, to).stream()
                .map(row -> {
                    AriState ari = ariStates.get(row.date());
                    return Day.of(row, type.getOverbookRate(), planIds,
                            amounts.getOrDefault(row.date(), Map.of()),
                            caseIds.get(row.date()),
                            ari == null ? null : new Ari(ari.status(), ari.attempts()));
                })
                .toList();

        return new InventoryCalendarResponse(
                businessDate,
                RoomTypeSummary.of(type, inventoryJdbcRepository.findRoomCount(typeId, businessDate)),
                plans.stream().map(RatePlanSummary::from).toList(),
                outboxJdbcRepository.findLastAriSentAt(typeId),
                days);
    }
}
