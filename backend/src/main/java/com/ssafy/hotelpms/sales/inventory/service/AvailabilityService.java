package com.ssafy.hotelpms.sales.inventory.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.sales.inventory.domain.StayInventory;
import com.ssafy.hotelpms.sales.inventory.dto.AvailabilityResponse;
import com.ssafy.hotelpms.sales.inventory.dto.AvailabilityResponse.NightlyRate;
import com.ssafy.hotelpms.sales.inventory.dto.AvailabilityResponse.Result;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository.InventoryRow;
import com.ssafy.hotelpms.sales.rate.domain.RatePlan;
import com.ssafy.hotelpms.sales.rate.repository.DailyRateJdbcRepository;
import com.ssafy.hotelpms.sales.rate.repository.RatePlanRepository;
import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AvailabilityService {

    private static final Logger log = LoggerFactory.getLogger(AvailabilityService.class);

    private final RoomTypeRepository roomTypeRepository;
    private final RatePlanRepository ratePlanRepository;
    private final InventoryJdbcRepository inventoryJdbcRepository;
    private final DailyRateJdbcRepository dailyRateJdbcRepository;
    private final HotelSettingService hotelSettingService;

    @Transactional(readOnly = true)
    public AvailabilityResponse findAvailability(LocalDate checkInDate, LocalDate checkOutDate, int adults,
            int children) {
        validate(checkInDate, checkOutDate, adults, children);
        int nights = (int) ChronoUnit.DAYS.between(checkInDate, checkOutDate);
        LocalDate lastNight = checkOutDate.minusDays(1);

        List<RoomType> types = roomTypeRepository.findAllByOrderByRankAsc().stream()
                .filter(RoomType::isOnSale)
                .toList();
        List<RatePlan> plans = ratePlanRepository.findAllByOrderByIdAsc().stream()
                .filter(RatePlan::isOnSale)
                .toList();
        Map<Long, List<InventoryRow>> inventory = inventoryJdbcRepository.findRowsByType(checkInDate, lastNight);
        Map<Long, Map<Long, Map<LocalDate, Long>>> amounts =
                dailyRateJdbcRepository.findAmountsByType(checkInDate, lastNight);

        List<Result> results = new ArrayList<>();
        for (RoomType type : types) {
            Optional<StayInventory> stay = StayInventory.of(checkInDate, nights,
                    inventory.getOrDefault(type.getId(), List.of()), adults + children, type.getMaxOccupancy());
            if (stay.isEmpty()) {
                log.warn("availability skipped: no inventory row type={} {}~{}", type.getCode(), checkInDate,
                        lastNight);
                continue;
            }
            for (RatePlan plan : plans) {
                Map<LocalDate, Long> planAmounts = amounts.getOrDefault(type.getId(), Map.of())
                        .getOrDefault(plan.getId(), Map.of());
                Optional<List<NightlyRate>> nightlyRates = nightlyRates(checkInDate, nights, planAmounts);
                if (nightlyRates.isEmpty()) {
                    log.warn("availability skipped: no rate row type={} plan={} {}~{}", type.getCode(),
                            plan.getCode(), checkInDate, lastNight);
                    continue;
                }
                results.add(Result.of(type, plan, checkInDate, stay.get(), nightlyRates.get()));
            }
        }
        return new AvailabilityResponse(checkInDate, checkOutDate, nights, results);
    }

    private void validate(LocalDate checkInDate, LocalDate checkOutDate, int adults, int children) {
        List<FieldErrorResponse> errors = new ArrayList<>();
        if (checkInDate.isBefore(hotelSettingService.get().currentBusinessDate())) {
            errors.add(new FieldErrorResponse("checkInDate", "영업일 이전 날짜는 고를 수 없습니다"));
        }
        if (!checkOutDate.isAfter(checkInDate)) {
            errors.add(new FieldErrorResponse("checkOutDate", "체크아웃은 체크인 다음 날 이후여야 합니다"));
        }
        if (adults < 1) {
            errors.add(new FieldErrorResponse("adults", "성인은 1명 이상이어야 합니다"));
        }
        if (children < 0) {
            errors.add(new FieldErrorResponse("children", "아동은 0명 이상이어야 합니다"));
        }
        if (!errors.isEmpty()) {
            CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
            throw new CustomException(errorCode, errorCode.getMessage(), errors);
        }
    }

    private static Optional<List<NightlyRate>> nightlyRates(LocalDate checkInDate, int nights,
            Map<LocalDate, Long> amounts) {
        List<NightlyRate> rates = new ArrayList<>();
        for (int night = 0; night < nights; night++) {
            LocalDate date = checkInDate.plusDays(night);
            Long amount = amounts.get(date);
            if (amount == null) {
                return Optional.empty();
            }
            rates.add(new NightlyRate(date, amount));
        }
        return Optional.of(rates);
    }
}
