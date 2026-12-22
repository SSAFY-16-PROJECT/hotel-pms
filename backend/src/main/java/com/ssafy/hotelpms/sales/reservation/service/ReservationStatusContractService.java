package com.ssafy.hotelpms.sales.reservation.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.folio.FolioContract;
import com.ssafy.hotelpms.contract.folio.FolioContract.FolioSummary;
import com.ssafy.hotelpms.contract.folio.FolioContract.SettleCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract.EventType;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract.ReservationEvent;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.NoShowPreview;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.CheckInCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.CheckOutCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.NoShowCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.NoShowResult;
import com.ssafy.hotelpms.contract.reservation.ReservationSummary;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.reservation.domain.CancelDeadline;
import com.ssafy.hotelpms.sales.reservation.domain.CancelSettlement;
import com.ssafy.hotelpms.sales.reservation.domain.Reservation;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationNight;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationStatus;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationNightRepository;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class ReservationStatusContractService {

    private static final String NO_SHOW_FEE = "NO_SHOW_FEE";

    private final ReservationContractSupport support;
    private final ReservationRepository reservationRepository;
    private final ReservationNightRepository reservationNightRepository;
    private final FolioContract folioContract;
    private final ReservationEventContract reservationEventContract;

    public ReservationSummary checkIn(CheckInCommand command) {
        Reservation reservation = support.lock(command.reservationId(), command.expectedVersion(),
                ReservationStatus.CONFIRMED);
        checkDate(reservation.getCheckInDate(), command.businessDate());
        long guestBefore = reservation.getGuestId();
        Long actualGuestId = command.actualGuestId() == null || command.actualGuestId() == guestBefore
                ? null : command.actualGuestId();
        reservation.checkIn(actualGuestId, now());

        support.audit(command.actorId(), AuditAction.STATUS_CHANGE, reservation.getId(),
                Map.of("status", ReservationStatus.CONFIRMED.name()),
                Map.of("status", ReservationStatus.IN_HOUSE.name()), null);
        if (actualGuestId != null) {
            support.audit(command.actorId(), AuditAction.UPDATE, reservation.getId(),
                    Map.of("guestId", guestBefore), Map.of("guestId", actualGuestId), null);
        }
        return support.summaryAfterFlush(reservation);
    }

    public ReservationSummary checkOut(CheckOutCommand command) {
        Reservation reservation = support.lock(command.reservationId(), command.expectedVersion(),
                ReservationStatus.IN_HOUSE);
        checkDate(reservation.getCheckOutDate(), command.businessDate());
        reservation.checkOut(now());

        support.audit(command.actorId(), AuditAction.STATUS_CHANGE, reservation.getId(),
                Map.of("status", ReservationStatus.IN_HOUSE.name()),
                Map.of("status", ReservationStatus.CHECKED_OUT.name()), null);
        return support.summaryAfterFlush(reservation);
    }

    public NoShowResult markNoShow(NoShowCommand command) {
        Reservation reservation = support.lock(command.reservationId(), null, ReservationStatus.CONFIRMED);
        checkDate(reservation.getCheckInDate(), command.businessDate());
        reservation.markNoShow(now());
        ReservationSummary summary = support.summaryAfterFlush(reservation);

        support.returnRooms(reservation.getRoomTypeId(),
                reservation.getCheckInDate().datesUntil(reservation.getCheckOutDate()).toList());
        reservationEventContract.handle(new ReservationEvent(EventType.NO_SHOW, reservation.getId(),
                reservation.getRoomTypeId(), reservation.getCheckInDate(), reservation.getCheckOutDate(),
                command.businessDate(), command.actorId()));

        FolioSummary folio = folioOf(reservation);
        CancelSettlement settlement = noShowSettlement(reservation, folio);
        folioContract.settleAndClose(new SettleCommand(reservation.getId(), NO_SHOW_FEE,
                settlement.penaltyAmount(), settlement.refundAmount(), folio.prepaidMethod(),
                command.businessDate(), command.actorId()));

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", ReservationStatus.NO_SHOW.name());
        after.put("penaltyAmount", settlement.penaltyAmount());
        after.put("refundAmount", settlement.refundAmount());
        support.audit(command.actorId(), AuditAction.STATUS_CHANGE, reservation.getId(),
                Map.of("status", ReservationStatus.CONFIRMED.name()), after, null);
        return new NoShowResult(summary, settlement.penaltyAmount(), settlement.refundAmount());
    }

    @Transactional(readOnly = true)
    public NoShowPreview previewNoShow(long reservationId, LocalDate businessDate) {
        Reservation reservation = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        checkDate(reservation.getCheckInDate(), businessDate);
        CancelSettlement settlement = noShowSettlement(reservation, folioOf(reservation));
        return new NoShowPreview(reservationId, settlement.penaltyAmount(), settlement.refundAmount());
    }

    private FolioSummary folioOf(Reservation reservation) {
        return folioContract.findFolioSummary(reservation.getId())
                .orElseThrow(() -> new IllegalStateException("폴리오가 없습니다: reservationId=" + reservation.getId()));
    }

    private CancelSettlement noShowSettlement(Reservation reservation, FolioSummary folio) {
        long firstNight = reservationNightRepository.findByIdReservationIdOrderByIdStayDate(reservation.getId())
                .stream().findFirst().map(ReservationNight::getRoomAmount).orElse(0L);
        return CancelSettlement.of(reservation.getCancelPolicy(), true, false, -folio.balance(), firstNight);
    }

    private static void checkDate(LocalDate date, LocalDate businessDate) {
        if (!date.equals(businessDate)) {
            throw new CustomException(SalesErrorCode.DATE_MISMATCH);
        }
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(CancelDeadline.SEOUL);
    }
}
