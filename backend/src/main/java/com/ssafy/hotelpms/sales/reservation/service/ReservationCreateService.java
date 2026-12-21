package com.ssafy.hotelpms.sales.reservation.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.folio.FolioContract;
import com.ssafy.hotelpms.contract.folio.FolioContract.OpenFolioCommand;
import com.ssafy.hotelpms.contract.folio.FolioContract.PaymentCommand;
import com.ssafy.hotelpms.contract.guest.GuestContract;
import com.ssafy.hotelpms.contract.guest.GuestContract.GuestBrief;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract.EventType;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract.ReservationEvent;
import com.ssafy.hotelpms.operations.guest.domain.GuestNames;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository.InventoryRow;
import com.ssafy.hotelpms.sales.rate.domain.RatePlan;
import com.ssafy.hotelpms.sales.rate.repository.DailyRateJdbcRepository;
import com.ssafy.hotelpms.sales.rate.repository.DailyRateJdbcRepository.RateRow;
import com.ssafy.hotelpms.sales.rate.repository.RatePlanRepository;
import com.ssafy.hotelpms.sales.reservation.domain.Reservation;
import com.ssafy.hotelpms.sales.reservation.domain.Reservation.NewFrontReservation;
import com.ssafy.hotelpms.sales.reservation.domain.Reservation.NewOtaReservation;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationNight;
import com.ssafy.hotelpms.sales.reservation.dto.OtaBookingCommand;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationCreateRequest;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationCreateRequest.GuestInput;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationCreateResponse;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationNightRepository;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationNoJdbcRepository;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationRepository;
import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReservationCreateService {

    private static final String AUDIT_TARGET = "RESERVATION";
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter NO_DATE = DateTimeFormatter.ofPattern("yyMMdd");
    private static final String OTA_PREPAID = "OTA_PREPAID";

    private final ReservationRepository reservationRepository;
    private final ReservationNightRepository reservationNightRepository;
    private final ReservationNoJdbcRepository reservationNoJdbcRepository;
    private final RoomTypeRepository roomTypeRepository;
    private final RatePlanRepository ratePlanRepository;
    private final InventoryJdbcRepository inventoryJdbcRepository;
    private final DailyRateJdbcRepository dailyRateJdbcRepository;
    private final HotelSettingService hotelSettingService;
    private final GuestContract guestContract;
    private final FolioContract folioContract;
    private final ReservationEventContract reservationEventContract;
    private final AuditLogService auditLogService;

    @Transactional
    public ReservationCreateResponse create(String idempotencyKey, ReservationCreateRequest request, long actorId) {
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        validate(idempotencyKey, request, businessDate);
        String requestHash = hash(request);

        reservationNoJdbcRepository.lockIdempotencyKey(idempotencyKey);
        Optional<Reservation> existing = reservationRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            if (!existing.get().getRequestHash().equals(requestHash)) {
                throw new CustomException(CommonErrorCode.IDEMPOTENCY_CONFLICT);
            }
            return response(existing.get());
        }

        RoomType type = roomTypeRepository.findById(request.roomTypeId())
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        RatePlan plan = ratePlanRepository.findById(request.ratePlanId())
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        List<LocalDate> dates = request.checkInDate().datesUntil(request.checkOutDate()).toList();

        List<InventoryRow> rows = inventoryJdbcRepository.lockRows(type.getId(), dates);
        checkSellable(type, plan, request, dates, rows);
        Map<LocalDate, Long> amounts = nightAmounts(type.getId(), plan.getId(), dates);
        long totalAmount = amounts.values().stream().mapToLong(Long::longValue).sum();
        if (totalAmount != request.expectedTotalAmount()) {
            throw new CustomException(SalesErrorCode.QUOTE_CHANGED);
        }

        long guestId = resolveGuest(request.guest());
        GuestBrief guest = guestContract.findGuestBriefs(List.of(guestId)).get(guestId);
        String bookedGuestName = request.guest().guestId() != null
                ? GuestNames.displayName(guest.nameKo(), guest.nameEn())
                : bookedName(request.guest());

        Reservation reservation = reservationRepository.saveAndFlush(Reservation.createFront(new NewFrontReservation(
                nextReservationNo(), guestId, bookedGuestName, type.getId(), plan.getId(), request.checkInDate(),
                request.checkOutDate(), request.adults(), request.children(), request.bookingRoute(),
                blankToNull(request.specialRequest()), request.eta(), plan.getCancelPolicy(),
                plan.getFreeCancelDays(), totalAmount, idempotencyKey, requestHash, actorId)));
        reservationNightRepository.saveAll(amounts.entrySet().stream()
                .map(entry -> ReservationNight.of(reservation.getId(), entry.getKey(), entry.getValue()))
                .toList());
        inventoryJdbcRepository.addSold(type.getId(), dates, 1);

        folioContract.openFolio(new OpenFolioCommand(reservation.getId(), businessDate, actorId));
        folioContract.recordPrepaid(new PaymentCommand(reservation.getId(), totalAmount, request.paymentMethod(),
                businessDate, actorId));
        reservationEventContract.handle(new ReservationEvent(EventType.CONFIRMED, reservation.getId(),
                type.getId(), request.checkInDate(), request.checkOutDate(), businessDate, actorId));

        auditLogService.record(new AuditEntry(AuditActor.user(actorId), AuditAction.CREATE, AUDIT_TARGET,
                reservation.getId(), null, auditAfter(reservation, guest, request.paymentMethod()), null));
        return ReservationCreateResponse.of(reservation, isNameCheckNeeded(bookedGuestName, guest));
    }

    @Transactional
    public Reservation createFromOta(OtaBookingCommand command, long actorId) {
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        RatePlan plan = ratePlanRepository.findById(command.ratePlanId())
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        List<LocalDate> dates = command.checkInDate().datesUntil(command.checkOutDate()).toList();
        List<InventoryRow> rows = inventoryJdbcRepository.lockRows(command.roomTypeId(), dates);
        if (rows.size() != dates.size()) {
            List<LocalDate> found = rows.stream().map(InventoryRow::date).toList();
            throw datesError(SalesErrorCode.OUT_OF_INVENTORY_RANGE,
                    dates.stream().filter(d -> !found.contains(d)).toList());
        }

        String name = command.guestName().strip();
        boolean korean = GuestNames.isKorean(name);
        long guestId = guestContract.findOrCreate(new GuestContract.GuestInput(korean ? name : null,
                korean ? null : name, command.guestPhone(), blankToNull(command.guestNationality()),
                command.guestEmail()));
        String bookedGuestName = korean ? GuestNames.normalizeKo(name) : GuestNames.normalizeEn(name);

        Reservation reservation = reservationRepository.saveAndFlush(Reservation.createOta(new NewOtaReservation(
                nextReservationNo(), guestId, bookedGuestName, command.roomTypeId(), plan.getId(),
                command.checkInDate(), command.checkOutDate(), command.adults(), command.children(),
                command.otaReservationNo(), command.revision(), blankToNull(command.specialRequest()),
                command.eta(), plan.getCancelPolicy(), plan.getFreeCancelDays(), command.totalAmount(),
                command.commissionAmount())));
        reservationNightRepository.saveAll(command.nightAmounts().entrySet().stream()
                .map(entry -> ReservationNight.of(reservation.getId(), entry.getKey(), entry.getValue()))
                .toList());
        inventoryJdbcRepository.addSold(command.roomTypeId(), dates, 1);

        folioContract.openFolio(new OpenFolioCommand(reservation.getId(), businessDate, actorId));
        folioContract.recordPrepaid(new PaymentCommand(reservation.getId(), command.totalAmount(),
                OTA_PREPAID, businessDate, actorId));
        reservationEventContract.handle(new ReservationEvent(EventType.CONFIRMED, reservation.getId(),
                command.roomTypeId(), command.checkInDate(), command.checkOutDate(), businessDate, actorId));

        GuestBrief guest = guestContract.findGuestBriefs(List.of(guestId)).get(guestId);
        Map<String, Object> after = auditAfter(reservation, guest, OTA_PREPAID);
        after.put("otaReservationNo", reservation.getOtaReservationNo());
        after.put("otaRevision", reservation.getOtaRevision());
        after.put("commissionAmount", reservation.getCommissionAmount());
        auditLogService.record(new AuditEntry(AuditActor.ota(), AuditAction.CREATE, AUDIT_TARGET,
                reservation.getId(), null, after, null));
        return reservation;
    }

    private void validate(String idempotencyKey, ReservationCreateRequest request, LocalDate businessDate) {
        List<FieldErrorResponse> errors = new ArrayList<>();
        if (!isUuid(idempotencyKey)) {
            errors.add(new FieldErrorResponse("Idempotency-Key", "요청 키가 없습니다. 화면을 새로 여십시오"));
        }
        if (request.checkInDate().isBefore(businessDate)) {
            errors.add(new FieldErrorResponse("checkInDate", "영업일 이전 날짜는 고를 수 없습니다"));
        }
        if (!request.checkOutDate().isAfter(request.checkInDate())) {
            errors.add(new FieldErrorResponse("checkOutDate", "체크아웃은 체크인 다음 날 이후여야 합니다"));
        }
        if (request.adults() < 1) {
            errors.add(new FieldErrorResponse("adults", "성인은 1명 이상이어야 합니다"));
        }
        if (request.children() < 0) {
            errors.add(new FieldErrorResponse("children", "아동은 0명 이상이어야 합니다"));
        }
        if (request.eta() != null && !isHalfHour(request.eta())) {
            errors.add(new FieldErrorResponse("eta", "도착 예정 시각은 30분 단위로 고르십시오"));
        }
        if (!request.paymentConfirmed()) {
            errors.add(new FieldErrorResponse("paymentConfirmed", "결제 받음을 확인하십시오"));
        }
        GuestInput guest = request.guest();
        if (guest.guestId() == null) {
            if (blankToNull(guest.nameKo()) == null && blankToNull(guest.nameEn()) == null) {
                errors.add(new FieldErrorResponse("guest.name", "한글 이름과 영문 이름 중 하나 이상 입력하십시오"));
            }
            if (blankToNull(guest.phone()) == null) {
                errors.add(new FieldErrorResponse("guest.phone", "연락처를 입력하십시오"));
            }
        }
        if (!errors.isEmpty()) {
            CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
            throw new CustomException(errorCode, errorCode.getMessage(), errors);
        }
    }

    private void checkSellable(RoomType type, RatePlan plan, ReservationCreateRequest request, List<LocalDate> dates,
            List<InventoryRow> rows) {
        if (!type.isOnSale() || !plan.isOnSale()) {
            throw new CustomException(SalesErrorCode.NOT_ON_SALE);
        }
        if (rows.size() != dates.size()) {
            List<LocalDate> found = rows.stream().map(InventoryRow::date).toList();
            throw datesError(SalesErrorCode.RATE_MISSING, dates.stream().filter(d -> !found.contains(d)).toList());
        }
        List<LocalDate> stopped = rows.stream().filter(InventoryRow::stopSell).map(InventoryRow::date).toList();
        if (!stopped.isEmpty()) {
            throw datesError(SalesErrorCode.STOP_SELL, stopped);
        }
        int minStay = rows.getFirst().minStay();
        if (dates.size() < minStay) {
            throw new CustomException(SalesErrorCode.MIN_STAY_NOT_MET,
                    "최소 %d박부터 예약할 수 있습니다.".formatted(minStay), Map.of("minStay", minStay));
        }
        if (request.adults() + request.children() > type.getMaxOccupancy()) {
            throw new CustomException(SalesErrorCode.OCCUPANCY_EXCEEDED,
                    "이 객실 타입의 최대 인원은 %d명입니다".formatted(type.getMaxOccupancy()),
                    Map.of("maxOccupancy", type.getMaxOccupancy()));
        }
        List<LocalDate> soldOut = rows.stream().filter(row -> row.frontAvailable() < 1)
                .map(InventoryRow::date).toList();
        if (!soldOut.isEmpty()) {
            throw datesError(SalesErrorCode.NO_INVENTORY, soldOut);
        }
    }

    private Map<LocalDate, Long> nightAmounts(long roomTypeId, long ratePlanId, List<LocalDate> dates) {
        Map<LocalDate, Long> found = dailyRateJdbcRepository.findRates(roomTypeId, List.of(ratePlanId), dates)
                .stream()
                .collect(Collectors.toMap(RateRow::date, RateRow::amount));
        List<LocalDate> missing = dates.stream().filter(date -> !found.containsKey(date)).toList();
        if (!missing.isEmpty()) {
            throw datesError(SalesErrorCode.RATE_MISSING, missing);
        }
        return dates.stream().collect(Collectors.toMap(Function.identity(), found::get, (a, b) -> a,
                LinkedHashMap::new));
    }

    private long resolveGuest(GuestInput guest) {
        if (guest.guestId() != null) {
            if (guestContract.findGuestBriefs(List.of(guest.guestId())).isEmpty()) {
                throw new CustomException(CommonErrorCode.NOT_FOUND);
            }
            return guest.guestId();
        }
        String nationality = blankToNull(guest.nationality());
        return guestContract.findOrCreate(new GuestContract.GuestInput(guest.nameKo(), guest.nameEn(),
                guest.phone(), nationality == null ? "KR" : nationality, guest.email()));
    }

    private String nextReservationNo() {
        LocalDate today = LocalDate.now(SEOUL);
        return "R%s-%04d".formatted(today.format(NO_DATE), reservationNoJdbcRepository.nextNo(today));
    }

    private ReservationCreateResponse response(Reservation reservation) {
        GuestBrief guest = guestContract.findGuestBriefs(List.of(reservation.getGuestId()))
                .get(reservation.getGuestId());
        return ReservationCreateResponse.of(reservation, isNameCheckNeeded(reservation.getBookedGuestName(), guest));
    }

    private static boolean isNameCheckNeeded(String bookedGuestName, GuestBrief guest) {
        return guest != null && !GuestNames.isSameName(bookedGuestName, guest.nameKo(), guest.nameEn());
    }

    private static String bookedName(GuestInput guest) {
        String nameKo = GuestNames.normalizeKo(guest.nameKo());
        return nameKo != null ? nameKo : GuestNames.normalizeEn(guest.nameEn());
    }

    private static Map<String, Object> auditAfter(Reservation reservation, GuestBrief guest, String paymentMethod) {
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("reservationNo", reservation.getReservationNo());
        after.put("guestId", reservation.getGuestId());
        after.put("bookedGuestName", reservation.getBookedGuestName());
        after.put("phone", guest.maskedPhone());
        after.put("email", guest.maskedEmail());
        after.put("roomTypeId", reservation.getRoomTypeId());
        after.put("ratePlanId", reservation.getRatePlanId());
        after.put("checkInDate", reservation.getCheckInDate());
        after.put("checkOutDate", reservation.getCheckOutDate());
        after.put("adults", reservation.getAdults());
        after.put("children", reservation.getChildren());
        after.put("totalAmount", reservation.getTotalAmount());
        after.put("paymentMethod", paymentMethod);
        return after;
    }

    private static CustomException datesError(SalesErrorCode errorCode, List<LocalDate> dates) {
        return new CustomException(errorCode, errorCode.getMessage(), Map.of("dates", dates));
    }

    private static boolean isHalfHour(LocalTime time) {
        return time.getSecond() == 0 && time.getNano() == 0 && time.getMinute() % 30 == 0;
    }

    private static boolean isUuid(String value) {
        if (value == null) {
            return false;
        }
        try {
            return UUID.fromString(value).toString().equalsIgnoreCase(value);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String hash(ReservationCreateRequest request) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(request.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
