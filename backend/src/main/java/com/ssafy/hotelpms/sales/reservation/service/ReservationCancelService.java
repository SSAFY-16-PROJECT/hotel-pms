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
import com.ssafy.hotelpms.contract.folio.FolioContract.FolioSummary;
import com.ssafy.hotelpms.contract.folio.FolioContract.SettleCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract.EventType;
import com.ssafy.hotelpms.contract.reservation.ReservationEventContract.ReservationEvent;
import com.ssafy.hotelpms.sales.exception.SalesErrorCode;
import com.ssafy.hotelpms.sales.inventory.repository.InventoryJdbcRepository;
import com.ssafy.hotelpms.sales.reservation.domain.CancelDeadline;
import com.ssafy.hotelpms.sales.reservation.domain.CancelSettlement;
import com.ssafy.hotelpms.sales.reservation.domain.Reservation;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationNight;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationSource;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationStatus;
import com.ssafy.hotelpms.sales.reservation.dto.CancelQuoteResponse;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationCancelRequest;
import com.ssafy.hotelpms.sales.reservation.dto.ReservationCancelResponse;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationNightRepository;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReservationCancelService {

    private static final String AUDIT_TARGET = "RESERVATION";
    private static final String PENALTY_CODE = "CANCEL_FEE";

    private final ReservationRepository reservationRepository;
    private final ReservationNightRepository reservationNightRepository;
    private final InventoryJdbcRepository inventoryJdbcRepository;
    private final HotelSettingService hotelSettingService;
    private final FolioContract folioContract;
    private final ReservationEventContract reservationEventContract;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public CancelQuoteResponse quote(long id, boolean hotelFault) {
        Reservation reservation = reservationRepository.findById(id)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        checkCancellable(reservation);
        return quoteOf(reservation, hotelFault, OffsetDateTime.now(CancelDeadline.SEOUL));
    }

    @Transactional
    public ReservationCancelResponse cancel(long id, ReservationCancelRequest request, long actorId) {
        if (request.overbookingCaseId() != null && request.overbookingMethod() == null) {
            CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
            throw new CustomException(errorCode, errorCode.getMessage(),
                    List.of(new FieldErrorResponse("overbookingMethod", "처리 방법을 고르십시오")));
        }
        Reservation reservation = reservationRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        if (reservation.getVersion() != request.version()) {
            throw new CustomException(CommonErrorCode.STALE_VERSION);
        }
        checkCancellable(reservation);
        OffsetDateTime now = OffsetDateTime.now(CancelDeadline.SEOUL);
        CancelQuoteResponse quote = quoteOf(reservation, request.hotelFault(), now);
        if (quote.refundAmount() != request.expectedRefundAmount()) {
            throw new CustomException(SalesErrorCode.QUOTE_CHANGED);
        }

        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        String before = reservation.getStatus().name();
        reservation.cancel(request.reason().strip(), now);
        reservationRepository.flush();

        List<LocalDate> dates = reservation.getCheckInDate().datesUntil(reservation.getCheckOutDate()).toList();
        inventoryJdbcRepository.lockRows(reservation.getRoomTypeId(), dates);
        inventoryJdbcRepository.addSold(reservation.getRoomTypeId(), dates, -1);

        reservationEventContract.handle(new ReservationEvent(EventType.CANCELLED, id, reservation.getRoomTypeId(),
                reservation.getCheckInDate(), reservation.getCheckOutDate(), businessDate, actorId));
        folioContract.settleAndClose(new SettleCommand(id, PENALTY_CODE, quote.penaltyAmount(),
                quote.refundAmount(), quote.refundMethod(), businessDate, actorId));

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", reservation.getStatus().name());
        after.put("penaltyAmount", quote.penaltyAmount());
        after.put("refundAmount", quote.refundAmount());
        after.put("refundMethod", quote.refundMethod());
        AuditAction action = request.hotelFault() ? AuditAction.CANCEL_HOTEL_FAULT : AuditAction.STATUS_CHANGE;
        auditLogService.record(new AuditEntry(AuditActor.user(actorId), action, AUDIT_TARGET, id,
                Map.of("status", before), after, reservation.getCancelReason()));
        return ReservationCancelResponse.of(reservation, quote.penaltyAmount(), quote.refundAmount(),
                quote.refundMethod());
    }

    @Transactional
    public CancelQuoteResponse cancelFromOta(Reservation reservation, boolean hotelFault, String reason,
            long actorId) {
        OffsetDateTime now = OffsetDateTime.now(CancelDeadline.SEOUL);
        CancelQuoteResponse quote = quoteOf(reservation, hotelFault, now);
        LocalDate businessDate = hotelSettingService.get().currentBusinessDate();
        long id = reservation.getId();
        String before = reservation.getStatus().name();
        reservation.cancel(reason, now);
        reservationRepository.flush();

        List<LocalDate> dates = reservation.getCheckInDate().datesUntil(reservation.getCheckOutDate()).toList();
        inventoryJdbcRepository.lockRows(reservation.getRoomTypeId(), dates);
        inventoryJdbcRepository.addSold(reservation.getRoomTypeId(), dates, -1);

        reservationEventContract.handle(new ReservationEvent(EventType.CANCELLED, id, reservation.getRoomTypeId(),
                reservation.getCheckInDate(), reservation.getCheckOutDate(), businessDate, actorId));
        folioContract.settleAndClose(new SettleCommand(id, PENALTY_CODE, quote.penaltyAmount(),
                quote.refundAmount(), quote.refundMethod(), businessDate, actorId));

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", reservation.getStatus().name());
        after.put("otaRevision", reservation.getOtaRevision());
        after.put("penaltyAmount", quote.penaltyAmount());
        after.put("refundAmount", quote.refundAmount());
        after.put("refundMethod", quote.refundMethod());
        AuditAction action = hotelFault ? AuditAction.CANCEL_HOTEL_FAULT : AuditAction.STATUS_CHANGE;
        auditLogService.record(new AuditEntry(AuditActor.ota(), action, AUDIT_TARGET, id,
                Map.of("status", before), after, reason));
        return quote;
    }

    private CancelQuoteResponse quoteOf(Reservation reservation, boolean hotelFault, OffsetDateTime now) {
        FolioSummary folio = folioContract.findFolioSummary(reservation.getId())
                .orElseThrow(() -> new IllegalStateException("폴리오가 없습니다: reservationId=" + reservation.getId()));
        long firstNight = reservationNightRepository.findByIdReservationIdOrderByIdStayDate(reservation.getId())
                .stream().findFirst().map(ReservationNight::getRoomAmount).orElse(0L);
        boolean passed = CancelDeadline.isPassed(reservation.getCheckInDate(), reservation.getFreeCancelDays(), now);
        CancelSettlement settlement = CancelSettlement.of(reservation.getCancelPolicy(), passed, hotelFault,
                -folio.balance(), firstNight);
        return new CancelQuoteResponse(folio.prepaidAmount(), folio.prepaidMethod(),
                reservation.getCancelPolicy().name(),
                CancelDeadline.of(reservation.getCheckInDate(), reservation.getFreeCancelDays()),
                reservation.getFreeCancelDays() != null && passed, settlement.penaltyAmount(),
                settlement.penaltyBasis().name(), settlement.refundAmount(), folio.prepaidMethod());
    }

    private static void checkCancellable(Reservation reservation) {
        if (reservation.getStatus() == ReservationStatus.IN_HOUSE) {
            throw new CustomException(SalesErrorCode.IN_HOUSE_CANCEL);
        }
        if (reservation.getStatus() != ReservationStatus.CONFIRMED) {
            throw new CustomException(SalesErrorCode.INVALID_STATUS);
        }
        if (reservation.getSource() == ReservationSource.MOCK_OTA) {
            throw new CustomException(SalesErrorCode.OTA_RESERVATION_LOCKED);
        }
    }
}
