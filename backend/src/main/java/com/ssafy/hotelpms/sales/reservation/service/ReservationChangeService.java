package com.ssafy.hotelpms.sales.reservation.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.assignment.AssignmentQueryContract;
import com.ssafy.hotelpms.contract.folio.FolioContract;
import com.ssafy.hotelpms.contract.folio.FolioContract.PaymentCommand;
import com.ssafy.hotelpms.contract.folio.FolioContract.PenaltyCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract.EventType;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract.ReservationEvent;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository.InventoryRow;
import com.ssafy.hotelpms.sales.rate.domain.CancelPolicy;
import com.ssafy.hotelpms.sales.rate.repository.DailyRateJdbcRepository;
import com.ssafy.hotelpms.sales.rate.repository.DailyRateJdbcRepository.RateRow;
import com.ssafy.hotelpms.sales.reservation.domain.CancelDeadline;
import com.ssafy.hotelpms.sales.reservation.domain.Reservation;
import com.ssafy.hotelpms.sales.reservation.domain.Reservation.ReservationChange;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationNight;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationSource;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationStatus;
import com.ssafy.hotelpms.sales.reservation.dto.ChangeQuoteResponse;
import com.ssafy.hotelpms.sales.reservation.dto.ChangeQuoteResponse.Assignment;
import com.ssafy.hotelpms.sales.reservation.dto.ChangeQuoteResponse.Current;
import com.ssafy.hotelpms.sales.reservation.dto.ChangeQuoteResponse.NightRow;
import com.ssafy.hotelpms.sales.reservation.dto.ChangeQuoteResponse.Proposed;
import com.ssafy.hotelpms.sales.reservation.dto.ChangeQuoteResponse.RoomTypeOption;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationChangeRequest;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationChangeResponse;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationNightRepository;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationRepository;
import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReservationChangeService {

    private static final String AUDIT_TARGET = "RESERVATION";
    private static final String PENALTY_CODE = "CANCEL_FEE";
    private static final String NO_INVENTORY_MESSAGE = "새 조건에 남은 객실이 없습니다. 기존 예약은 그대로입니다.";
    private static final String KEPT = "KEPT";
    private static final String NEW = "NEW";
    private static final String REMOVED = "REMOVED";

    private final ReservationRepository reservationRepository;
    private final ReservationNightRepository reservationNightRepository;
    private final RoomTypeRepository roomTypeRepository;
    private final InventoryJdbcRepository inventoryJdbcRepository;
    private final DailyRateJdbcRepository dailyRateJdbcRepository;
    private final HotelSettingService hotelSettingService;
    private final FolioContract folioContract;
    private final AssignmentQueryContract assignmentQueryContract;
    private final ReservationEventContract reservationEventContract;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public ChangeQuoteResponse quote(long id, ChangeInput input) {
        validate(input, hotelSettingService.get().currentBusinessDate());
        Reservation reservation = reservationRepository.findById(id)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        checkChangeable(reservation);
        return calculate(reservation, input).response();
    }

    @Transactional
    public ReservationChangeResponse change(long id, ReservationChangeRequest request, long actorId) {
        ChangeInput input = new ChangeInput(request.checkInDate(), request.checkOutDate(), request.adults(),
                request.children(), request.roomTypeId());
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        validate(input, businessDate);
        Reservation reservation = reservationRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (reservation.getVersion() != request.version()) {
            throw new CustomException(CommonErrorCode.STALE_VERSION);
        }
        checkChangeable(reservation);
        if (input.isSameAs(reservation)) {
            throw fieldError("checkInDate", "바뀐 내용이 없습니다");
        }

        lockInventory(reservation, input);
        Calculation calculation = calculate(reservation, input);
        ChangeQuoteResponse quote = calculation.response();
        if (calculation.block() != null) {
            throw calculation.block().exception();
        }
        if (quote.newTotalAmount() != request.expectedNewTotalAmount()) {
            throw new CustomException(SalesErrorCode.QUOTE_CHANGED);
        }
        if (quote.additionalPrepaidAmount() > 0 && request.paymentMethod() == null) {
            throw fieldError("paymentMethod", "결제 수단을 고르십시오");
        }

        Map<String, Object> before = snapshot(reservation);
        long oldTypeId = reservation.getRoomTypeId();
        boolean stayChanged = oldTypeId != input.roomTypeId()
                || !reservation.getCheckInDate().equals(input.checkInDate())
                || !reservation.getCheckOutDate().equals(input.checkOutDate());

        if (!calculation.releasedDates().isEmpty()) {
            inventoryJdbcRepository.addSold(oldTypeId, calculation.releasedDates(), -1);
        }
        if (!calculation.occupiedDates().isEmpty()) {
            inventoryJdbcRepository.addSold(input.roomTypeId(), calculation.occupiedDates(), 1);
        }
        replaceNights(id, quote.nightRows());
        reservation.change(new ReservationChange(input.checkInDate(), input.checkOutDate(), input.adults(),
                        input.children(), input.roomTypeId(), quote.newTotalAmount()),
                OffsetDateTime.now(CancelDeadline.SEOUL));
        reservationRepository.flush();

        if (quote.additionalPrepaidAmount() > 0) {
            folioContract.recordPrepaid(new PaymentCommand(id, quote.additionalPrepaidAmount(),
                    request.paymentMethod(), businessDate, actorId));
        }
        if (quote.penaltyAmount() > 0) {
            folioContract.recordPenalty(new PenaltyCommand(id, PENALTY_CODE, quote.penaltyAmount(), businessDate,
                    actorId));
        }
        if (quote.refundAmount() > 0) {
            folioContract.recordRefund(new PaymentCommand(id, quote.refundAmount(), quote.refundMethod(),
                    businessDate, actorId));
        }
        if (stayChanged) {
            reservationEventContract.handle(new ReservationEvent(EventType.DATES_CHANGED, id, input.roomTypeId(),
                    input.checkInDate(), input.checkOutDate(), businessDate, actorId));
        }
        auditLogService.record(new AuditEntry(AuditActor.user(actorId), AuditAction.UPDATE, AUDIT_TARGET, id,
                before, snapshot(reservation), null));
        return ReservationChangeResponse.of(reservation, quote);
    }

    private Calculation calculate(Reservation reservation, ChangeInput input) {
        RoomType newType = roomTypeRepository.findById(input.roomTypeId())
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        List<RoomType> types = roomTypeRepository.findAllByOrderByRankAsc();
        RoomType currentType = types.stream().filter(type -> type.getId() == reservation.getRoomTypeId())
                .findFirst().orElseThrow();
        boolean typeChanged = newType.getId() != currentType.getId();

        Map<LocalDate, Long> oldAmounts = reservationNightRepository
                .findByIdReservationIdOrderByIdStayDate(reservation.getId()).stream()
                .collect(Collectors.toMap(night -> night.getId().getStayDate(), ReservationNight::getRoomAmount,
                        (a, b) -> a, LinkedHashMap::new));
        List<LocalDate> newDates = input.dates();
        Set<LocalDate> released = new TreeSet<>(oldAmounts.keySet());
        Set<LocalDate> occupied = new TreeSet<>(newDates);
        if (!typeChanged) {
            released.removeAll(newDates);
            occupied.removeAll(oldAmounts.keySet());
        }
        long rateTypeId = typeChanged ? newType.getId() : reservation.getBookedRoomTypeId();
        Map<LocalDate, Long> rates = dailyRateJdbcRepository
                .findRates(rateTypeId, List.of(reservation.getRatePlanId()), occupied).stream()
                .collect(Collectors.toMap(RateRow::date, RateRow::amount));

        List<NightRow> nightRows = new ArrayList<>();
        released.forEach(date -> nightRows.add(new NightRow(date, oldAmounts.get(date), REMOVED)));
        for (LocalDate date : newDates) {
            boolean kept = !occupied.contains(date);
            nightRows.add(new NightRow(date, kept ? oldAmounts.get(date) : rates.get(date), kept ? KEPT : NEW));
        }
        nightRows.sort(Comparator.comparing(NightRow::stayDate)
                .thenComparing(row -> REMOVED.equals(row.kind()) ? 0 : 1));
        long newTotal = nightRows.stream().filter(row -> !REMOVED.equals(row.kind()))
                .map(NightRow::amount).filter(Objects::nonNull).mapToLong(Long::longValue).sum();
        long difference = newTotal - reservation.getTotalAmount();

        OffsetDateTime now = OffsetDateTime.now(CancelDeadline.SEOUL);
        boolean passed = CancelDeadline.isPassed(reservation.getCheckInDate(), reservation.getFreeCancelDays(), now);
        long firstRemoved = released.stream().findFirst().map(oldAmounts::get).orElse(0L);
        Money money = Money.of(reservation.getCancelPolicy(), passed, difference,
                newDates.size() < reservation.nights(), firstRemoved);
        String refundMethod = folioContract.findFolioSummary(reservation.getId())
                .map(FolioContract.FolioSummary::prepaidMethod).orElse(null);

        Map<Long, List<InventoryRow>> rowsByType = inventoryJdbcRepository
                .findRowsByType(input.checkInDate(), input.checkOutDate().minusDays(1));
        List<RoomTypeOption> options = types.stream()
                .map(type -> option(type, rowsByType.getOrDefault(type.getId(), List.of()), newDates,
                        type.getId() == currentType.getId() ? oldAmounts.keySet() : Set.of(), input.persons(),
                        currentType.getId()))
                .toList();
        Block block = block(newType, typeChanged, input, occupied, rates.keySet(),
                rowsByType.getOrDefault(newType.getId(), List.of()));

        Assignment assignment = assignmentQueryContract.previewDatesChange(reservation.getId(), newType.getId(),
                        input.checkInDate(), input.checkOutDate())
                .map(preview -> new Assignment(preview.roomNo(), preview.effect().name(),
                        preview.releaseReason() == null ? null : preview.releaseReason().name(),
                        preview.conflictDate()))
                .orElse(null);

        ChangeQuoteResponse response = new ChangeQuoteResponse(
                new Current(reservation.getCheckInDate(), reservation.getCheckOutDate(), reservation.nights(),
                        currentType.getId(), currentType.getCode(), reservation.getTotalAmount()),
                new Proposed(input.checkInDate(), input.checkOutDate(), newDates.size(), newType.getId(),
                        newType.getCode(), input.adults(), input.children()),
                nightRows, newTotal, difference, money.additional(), money.penalty(), money.refund(), refundMethod,
                CancelDeadline.of(reservation.getCheckInDate(), reservation.getFreeCancelDays()),
                reservation.getFreeCancelDays() != null && passed, assignment, options, block == null,
                block == null ? null : block.code().getCode(), block == null ? null : block.screenMessage());
        return new Calculation(response, block, released, occupied);
    }

    private static RoomTypeOption option(RoomType type, List<InventoryRow> rows, List<LocalDate> dates,
            Set<LocalDate> ownDates, int persons, long currentTypeId) {
        Map<LocalDate, InventoryRow> byDate = rows.stream()
                .collect(Collectors.toMap(InventoryRow::date, Function.identity()));
        int available = dates.stream()
                .mapToInt(date -> byDate.containsKey(date)
                        ? byDate.get(date).frontAvailable() + (ownDates.contains(date) ? 1 : 0) : 0)
                .min().orElse(0);
        available = Math.max(available, 0);
        boolean selectable = (type.isOnSale() || type.getId() == currentTypeId)
                && persons <= type.getMaxOccupancy() && available >= 1;
        return new RoomTypeOption(type.getId(), type.getCode(), type.getNameKo(), type.getMaxOccupancy(), available,
                selectable);
    }

    private static Block block(RoomType newType, boolean typeChanged, ChangeInput input, Set<LocalDate> occupied,
            Set<LocalDate> ratedDates, List<InventoryRow> rows) {
        if (typeChanged && !newType.isOnSale()) {
            return Block.of(SalesErrorCode.NOT_ON_SALE);
        }
        Map<LocalDate, InventoryRow> byDate = rows.stream()
                .collect(Collectors.toMap(InventoryRow::date, Function.identity()));
        List<LocalDate> missing = occupied.stream()
                .filter(date -> !byDate.containsKey(date) || !ratedDates.contains(date)).toList();
        if (!missing.isEmpty()) {
            return Block.dates(SalesErrorCode.RATE_MISSING, missing);
        }
        List<LocalDate> stopped = occupied.stream().filter(date -> byDate.get(date).stopSell()).toList();
        if (!stopped.isEmpty()) {
            return Block.dates(SalesErrorCode.STOP_SELL, stopped);
        }
        if (occupied.contains(input.checkInDate())) {
            int minStay = byDate.get(input.checkInDate()).minStay();
            if (input.dates().size() < minStay) {
                return new Block(SalesErrorCode.MIN_STAY_NOT_MET, "최소 %d박부터 예약할 수 있습니다.".formatted(minStay),
                        Map.of("minStay", minStay));
            }
        }
        if (input.persons() > newType.getMaxOccupancy()) {
            return new Block(SalesErrorCode.OCCUPANCY_EXCEEDED,
                    "이 객실 타입의 최대 인원은 %d명입니다".formatted(newType.getMaxOccupancy()),
                    Map.of("maxOccupancy", newType.getMaxOccupancy()));
        }
        List<LocalDate> soldOut = occupied.stream().filter(date -> byDate.get(date).frontAvailable() < 1).toList();
        if (!soldOut.isEmpty()) {
            return Block.dates(SalesErrorCode.NO_INVENTORY, soldOut);
        }
        return null;
    }

    private void lockInventory(Reservation reservation, ChangeInput input) {
        List<LocalDate> oldDates = reservation.getCheckInDate().datesUntil(reservation.getCheckOutDate()).toList();
        long oldTypeId = reservation.getRoomTypeId();
        long newTypeId = input.roomTypeId();
        if (oldTypeId == newTypeId) {
            Set<LocalDate> dates = new TreeSet<>(oldDates);
            dates.addAll(input.dates());
            inventoryJdbcRepository.lockRows(oldTypeId, dates);
            return;
        }
        if (oldTypeId < newTypeId) {
            inventoryJdbcRepository.lockRows(oldTypeId, oldDates);
            inventoryJdbcRepository.lockRows(newTypeId, input.dates());
        } else {
            inventoryJdbcRepository.lockRows(newTypeId, input.dates());
            inventoryJdbcRepository.lockRows(oldTypeId, oldDates);
        }
    }

    private void replaceNights(long reservationId, List<NightRow> rows) {
        Map<LocalDate, ReservationNight> current = reservationNightRepository
                .findByIdReservationIdOrderByIdStayDate(reservationId).stream()
                .collect(Collectors.toMap(night -> night.getId().getStayDate(), Function.identity()));
        List<ReservationNight> removed = rows.stream().filter(row -> REMOVED.equals(row.kind()))
                .map(row -> current.get(row.stayDate())).toList();
        reservationNightRepository.deleteAll(removed);
        reservationNightRepository.flush();
        reservationNightRepository.saveAll(rows.stream().filter(row -> NEW.equals(row.kind()))
                .map(row -> ReservationNight.of(reservationId, row.stayDate(), row.amount())).toList());
    }

    private static void validate(ChangeInput input, LocalDate businessDate) {
        List<FieldErrorResponse> errors = new ArrayList<>();
        if (input.checkInDate().isBefore(businessDate)) {
            errors.add(new FieldErrorResponse("checkInDate", "영업일 이전 날짜는 고를 수 없습니다"));
        }
        if (!input.checkOutDate().isAfter(input.checkInDate())) {
            errors.add(new FieldErrorResponse("checkOutDate", "체크아웃은 체크인 다음 날 이후여야 합니다"));
        }
        if (input.adults() < 1) {
            errors.add(new FieldErrorResponse("adults", "성인은 1명 이상이어야 합니다"));
        }
        if (input.children() < 0) {
            errors.add(new FieldErrorResponse("children", "아동은 0명 이상이어야 합니다"));
        }
        if (!errors.isEmpty()) {
            CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
            throw new CustomException(errorCode, errorCode.getMessage(), errors);
        }
    }

    private static void checkChangeable(Reservation reservation) {
        if (reservation.getStatus() != ReservationStatus.CONFIRMED) {
            throw new CustomException(SalesErrorCode.INVALID_STATUS);
        }
        if (reservation.getSource() == ReservationSource.MOCK_OTA) {
            throw new CustomException(SalesErrorCode.OTA_RESERVATION_LOCKED);
        }
    }

    private static Map<String, Object> snapshot(Reservation reservation) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("checkInDate", reservation.getCheckInDate());
        values.put("checkOutDate", reservation.getCheckOutDate());
        values.put("adults", reservation.getAdults());
        values.put("children", reservation.getChildren());
        values.put("roomTypeId", reservation.getRoomTypeId());
        values.put("totalAmount", reservation.getTotalAmount());
        return values;
    }

    private static CustomException fieldError(String field, String message) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return new CustomException(errorCode, errorCode.getMessage(), List.of(new FieldErrorResponse(field, message)));
    }

    public record ChangeInput(LocalDate checkInDate, LocalDate checkOutDate, int adults, int children,
                              long roomTypeId) {

        List<LocalDate> dates() {
            return checkInDate.datesUntil(checkOutDate).toList();
        }

        int persons() {
            return adults + children;
        }

        boolean isSameAs(Reservation reservation) {
            return checkInDate.equals(reservation.getCheckInDate())
                    && checkOutDate.equals(reservation.getCheckOutDate())
                    && adults == reservation.getAdults() && children == reservation.getChildren()
                    && roomTypeId == reservation.getRoomTypeId();
        }
    }

    private record Calculation(ChangeQuoteResponse response, Block block, Set<LocalDate> releasedDates,
                               Set<LocalDate> occupiedDates) {
    }

    private record Money(long additional, long penalty, long refund) {

        static Money of(CancelPolicy policy, boolean deadlinePassed, long difference, boolean fewerNights,
                long firstRemovedAmount) {
            if (difference >= 0) {
                return new Money(difference, 0, 0);
            }
            long decrease = -difference;
            if (policy == CancelPolicy.FREE_CANCEL && !deadlinePassed) {
                return new Money(0, 0, decrease);
            }
            if (policy == CancelPolicy.FREE_CANCEL && fewerNights) {
                long penalty = Math.min(firstRemovedAmount, decrease);
                return new Money(0, penalty, decrease - penalty);
            }
            return new Money(0, decrease, 0);
        }
    }

    private record Block(SalesErrorCode code, String message, Map<String, Object> detail) {

        static Block of(SalesErrorCode code) {
            return new Block(code, code.getMessage(), null);
        }

        static Block dates(SalesErrorCode code, List<LocalDate> dates) {
            return new Block(code, code.getMessage(), Map.of("dates", dates));
        }

        String screenMessage() {
            return code == SalesErrorCode.NO_INVENTORY ? NO_INVENTORY_MESSAGE : message;
        }

        CustomException exception() {
            return detail == null ? new CustomException(code, message) : new CustomException(code, message, detail);
        }
    }
}
