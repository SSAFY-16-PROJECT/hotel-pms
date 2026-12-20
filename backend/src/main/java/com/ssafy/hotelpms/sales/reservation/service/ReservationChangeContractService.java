package com.ssafy.hotelpms.sales.reservation.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.DepartEarlyCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.ExtendStayCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.RevertUpgradeCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.TouchCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationChangeContract.UpgradeCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.rate.repository.DailyRateJdbcRepository;
import com.ssafy.hotelpms.sales.rate.repository.DailyRateJdbcRepository.RateRow;
import com.ssafy.hotelpms.sales.reservation.domain.CancelDeadline;
import com.ssafy.hotelpms.sales.reservation.domain.Reservation;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationNight;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationSource;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationStatus;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationNightRepository;
import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import com.ssafy.hotelpms.sales.roomtype.repository.RoomTypeRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class ReservationChangeContractService {

    private static final DateTimeFormatter MONTH_DAY = DateTimeFormatter.ofPattern("MM.dd");
    private static final String UPGRADE_SOLD_OUT = "상위 타입에 남은 객실이 없습니다.";
    private static final String REVERT_SOLD_OUT = "원래 타입에 남은 객실이 없어 되돌릴 수 없습니다.";

    private final ReservationContractSupport support;
    private final ReservationNightRepository reservationNightRepository;
    private final DailyRateJdbcRepository dailyRateJdbcRepository;
    private final RoomTypeRepository roomTypeRepository;

    public ReservationSummary touchForAssignment(TouchCommand command) {
        Reservation reservation = support.lock(command.reservationId(), command.expectedVersion(),
                ReservationStatus.CONFIRMED, ReservationStatus.IN_HOUSE);
        reservation.touch(now());
        return support.summaryAfterFlush(reservation);
    }

    public ReservationSummary upgrade(UpgradeCommand command) {
        Reservation reservation = support.lock(command.reservationId(), command.expectedVersion(),
                ReservationStatus.CONFIRMED, ReservationStatus.IN_HOUSE);
        if (command.newRoomTypeId() == reservation.getRoomTypeId()
                || rankOf(command.newRoomTypeId()) <= rankOf(reservation.getBookedRoomTypeId())) {
            throw new CustomException(SalesErrorCode.NOT_HIGHER_TYPE);
        }
        return moveType(reservation, command.newRoomTypeId(), command.businessDate(), command.actorId(),
                UPGRADE_SOLD_OUT);
    }

    public ReservationSummary revertUpgrade(RevertUpgradeCommand command) {
        Reservation reservation = support.lock(command.reservationId(), command.expectedVersion(),
                ReservationStatus.CONFIRMED, ReservationStatus.IN_HOUSE);
        if (!reservation.isUpgraded()) {
            throw new CustomException(SalesErrorCode.INVALID_STATUS);
        }
        return moveType(reservation, reservation.getBookedRoomTypeId(), command.businessDate(), command.actorId(),
                REVERT_SOLD_OUT);
    }

    public ReservationSummary extendStay(ExtendStayCommand command) {
        Reservation reservation = support.lock(command.reservationId(), command.expectedVersion(),
                ReservationStatus.IN_HOUSE);
        if (reservation.getSource() == ReservationSource.MOCK_OTA) {
            throw new CustomException(SalesErrorCode.OTA_EXTENSION);
        }
        LocalDate oldCheckOut = reservation.getCheckOutDate();
        if (command.newCheckOutDate() == null || !command.newCheckOutDate().isAfter(oldCheckOut)) {
            CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
            throw new CustomException(errorCode, errorCode.getMessage(),
                    List.of(new FieldErrorResponse("newCheckOutDate", "지금 체크아웃일보다 뒤여야 합니다")));
        }
        List<LocalDate> added = oldCheckOut.datesUntil(command.newCheckOutDate()).toList();
        Map<LocalDate, Long> rates = dailyRateJdbcRepository
                .findRates(reservation.getBookedRoomTypeId(), List.of(reservation.getRatePlanId()), added).stream()
                .collect(Collectors.toMap(RateRow::date, RateRow::amount));
        List<LocalDate> missing = added.stream().filter(date -> !rates.containsKey(date)).toList();
        if (!missing.isEmpty()) {
            throw new CustomException(SalesErrorCode.RATE_MISSING, SalesErrorCode.RATE_MISSING.getMessage(),
                    Map.of("dates", missing));
        }
        String typeCode = codeOf(reservation.getRoomTypeId());
        support.takeRooms(reservation.getRoomTypeId(), added,
                blocked -> "%s에 %s 남은 객실이 없습니다.".formatted(blocked.getFirst().format(MONTH_DAY), typeCode));

        long oldTotal = reservation.getTotalAmount();
        long addedAmount = rates.values().stream().mapToLong(Long::longValue).sum();
        reservationNightRepository.saveAll(added.stream()
                .map(date -> ReservationNight.of(reservation.getId(), date, rates.get(date)))
                .toList());
        reservation.changeCheckOut(command.newCheckOutDate(), oldTotal + addedAmount, now());
        ReservationSummary summary = support.summaryAfterFlush(reservation);
        support.audit(command.actorId(), AuditAction.UPDATE, reservation.getId(),
                Map.of("checkOutDate", oldCheckOut, "totalAmount", oldTotal),
                Map.of("checkOutDate", command.newCheckOutDate(), "totalAmount", reservation.getTotalAmount()),
                null);
        return summary;
    }

    public ReservationSummary departEarly(DepartEarlyCommand command) {
        Reservation reservation = support.lock(command.reservationId(), command.expectedVersion(),
                ReservationStatus.IN_HOUSE);
        LocalDate businessDate = command.businessDate();
        LocalDate oldCheckOut = reservation.getCheckOutDate();
        if (!businessDate.isAfter(reservation.getCheckInDate()) || !businessDate.isBefore(oldCheckOut)) {
            throw new CustomException(SalesErrorCode.DATE_MISMATCH);
        }
        List<ReservationNight> removed = reservationNightRepository
                .findByIdReservationIdOrderByIdStayDate(reservation.getId()).stream()
                .filter(night -> !night.getId().getStayDate().isBefore(businessDate))
                .toList();
        support.returnRooms(reservation.getRoomTypeId(),
                removed.stream().map(night -> night.getId().getStayDate()).toList());
        reservationNightRepository.deleteAll(removed);

        long oldTotal = reservation.getTotalAmount();
        long removedAmount = removed.stream().mapToLong(ReservationNight::getRoomAmount).sum();
        reservation.changeCheckOut(businessDate, oldTotal - removedAmount, now());
        ReservationSummary summary = support.summaryAfterFlush(reservation);
        support.audit(command.actorId(), AuditAction.UPDATE, reservation.getId(),
                Map.of("checkOutDate", oldCheckOut, "totalAmount", oldTotal),
                Map.of("checkOutDate", businessDate, "totalAmount", reservation.getTotalAmount()), null);
        return summary;
    }

    private ReservationSummary moveType(Reservation reservation, long newTypeId, LocalDate businessDate,
            long actorId, String soldOutMessage) {
        long oldTypeId = reservation.getRoomTypeId();
        LocalDate from = reservation.getCheckInDate().isAfter(businessDate)
                ? reservation.getCheckInDate() : businessDate;
        List<LocalDate> dates = from.isBefore(reservation.getCheckOutDate())
                ? from.datesUntil(reservation.getCheckOutDate()).toList() : List.of();
        if (oldTypeId < newTypeId) {
            support.returnRooms(oldTypeId, dates);
            support.takeRooms(newTypeId, dates, blocked -> soldOutMessage);
        } else {
            support.takeRooms(newTypeId, dates, blocked -> soldOutMessage);
            support.returnRooms(oldTypeId, dates);
        }
        reservation.changeRoomType(newTypeId, now());
        ReservationSummary summary = support.summaryAfterFlush(reservation);
        support.audit(actorId, AuditAction.UPDATE, reservation.getId(), Map.of("roomTypeId", oldTypeId),
                Map.of("roomTypeId", newTypeId), null);
        return summary;
    }

    private String codeOf(long roomTypeId) {
        return roomTypeRepository.findById(roomTypeId).map(RoomType::getCode).orElse("");
    }

    private int rankOf(long roomTypeId) {
        return roomTypeRepository.findById(roomTypeId)
                .map(RoomType::getRank)
                .map(Short::intValue)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(CancelDeadline.SEOUL);
    }
}
