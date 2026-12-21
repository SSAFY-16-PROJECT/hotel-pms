package com.ssafy.hotelpms.channel.inbound.service;

import com.ssafy.hotelpms.channel.exception.ChannelErrorCode;
import com.ssafy.hotelpms.channel.inbound.domain.InboundStatus;
import com.ssafy.hotelpms.channel.inbound.dto.ReservationNotifRequest;
import com.ssafy.hotelpms.channel.inbound.dto.ReservationNotifRequest.Night;
import com.ssafy.hotelpms.channel.inbound.dto.ReservationNotifResponse;
import com.ssafy.hotelpms.channel.inbound.repository.InboundMessageJdbcRepository;
import com.ssafy.hotelpms.channel.inbound.repository.InboundMessageJdbcRepository.InboundRow;
import com.ssafy.hotelpms.channel.mapping.domain.ChannelMappingStatus;
import com.ssafy.hotelpms.channel.mapping.repository.ChannelMappingJdbcRepository;
import com.ssafy.hotelpms.channel.mapping.repository.ChannelMappingJdbcRepository.MappingRow;
import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.exception.ErrorCode;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.sales.reservation.domain.Reservation;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationSource;
import com.ssafy.hotelpms.sales.reservation.dto.OtaBookingCommand;
import com.ssafy.hotelpms.sales.reservation.repository.ReservationRepository;
import com.ssafy.hotelpms.sales.reservation.service.ReservationCancelService;
import com.ssafy.hotelpms.sales.reservation.service.ReservationCreateService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class ReservationNotifService {

    private static final Logger log = LoggerFactory.getLogger(ReservationNotifService.class);
    private static final String MESSAGE_TYPE = "RESERVATION_NOTIF";
    private static final String NEW = "NEW";
    private static final String CANCEL = "CANCEL";
    private static final String HOTEL_FAULT = "HOTEL_FAULT";
    private static final Set<String> CANCEL_REASONS = Set.of("GUEST_REQUEST", HOTEL_FAULT);
    private static final String SYSTEM_LOGIN_ID = "system";
    private static final String LOCK_NOT_AVAILABLE = "55P03";

    private final OtaSignatureVerifier signatureVerifier;
    private final JsonMapper jsonMapper;
    private final Validator validator;
    private final TransactionTemplate transactionTemplate;
    private final HotelSettingService hotelSettingService;
    private final InboundMessageJdbcRepository inboundRepository;
    private final ChannelMappingJdbcRepository mappingRepository;
    private final ReservationRepository reservationRepository;
    private final ReservationCreateService reservationCreateService;
    private final ReservationCancelService reservationCancelService;
    private final AppUserRepository appUserRepository;

    public NotifReply receive(String sentAt, String signature, byte[] body) {
        signatureVerifier.verify(sentAt, signature, body);
        ReservationNotifRequest request = parse(body);
        validate(request);
        String payload = new String(body, StandardCharsets.UTF_8);
        try {
            return transactionTemplate.execute(status -> process(request, payload));
        } catch (CustomException e) {
            if (e.getErrorCode() != CommonErrorCode.IDEMPOTENCY_CONFLICT
                    && e.getErrorCode() != ChannelErrorCode.MESSAGE_IN_PROGRESS) {
                recordFailure(request, payload, e);
            }
            throw e;
        } catch (RuntimeException e) {
            log.error("예약 통보 처리 실패 messageId={}", request.messageId(), e);
            CustomException failure = new CustomException(ChannelErrorCode.TEMPORARY_FAILURE);
            recordFailure(request, payload, failure);
            throw failure;
        }
    }

    private NotifReply process(ReservationNotifRequest request, String payload) {
        ReservationNotifRequest.Reservation notif = request.reservation();
        inboundRepository.setLockTimeout();
        inboundRepository.insertReceivedIfAbsent(request.messageId(), request.eventType(),
                notif.otaReservationNo(), notif.revision(), payload);
        InboundRow row = lockActive(request.messageId());
        if (!row.payloadHash().equals(inboundRepository.hashOf(payload))) {
            throw new CustomException(CommonErrorCode.IDEMPOTENCY_CONFLICT);
        }
        if (row.status() == InboundStatus.PROCESSED) {
            inboundRepository.insertDuplicate(request.messageId(), request.eventType(), notif.otaReservationNo(),
                    notif.revision(), payload, row.responseCode(), row.responseBody());
            return new NotifReply(row.responseCode(), row.responseBody());
        }

        Outcome outcome = apply(request);
        String body = toJson(BaseResponse.success(new ReservationNotifResponse(request.messageId(),
                outcome.status().name(), outcome.reservationNo(), null, outcome.note())));
        inboundRepository.finish(row.id(), outcome.status(), outcome.failReason(), outcome.reservationId(), 200,
                body);
        return new NotifReply(200, body);
    }

    private InboundRow lockActive(UUID messageId) {
        try {
            return inboundRepository.lockActive(messageId).orElseThrow();
        } catch (RuntimeException e) {
            if (isLockTimeout(e)) {
                throw new CustomException(ChannelErrorCode.MESSAGE_IN_PROGRESS);
            }
            throw e;
        }
    }

    private Outcome apply(ReservationNotifRequest request) {
        ReservationNotifRequest.Reservation notif = request.reservation();
        MappingRow mapping = mappingRepository.findByProductCode(notif.productCode())
                .filter(row -> row.status() != ChannelMappingStatus.UNMAPPED)
                .orElseThrow(() -> unmapped(notif.productCode()));
        long actorId = systemUserId();
        Optional<Reservation> existing = reservationRepository.findByOtaReservationNoForUpdate(
                ReservationSource.MOCK_OTA, notif.otaReservationNo());
        if (existing.isPresent() && notif.revision() <= existing.get().getOtaRevision()) {
            String reason = "이전 버전(%d ≤ 저장된 %d), 반영 안 함"
                    .formatted(notif.revision(), existing.get().getOtaRevision());
            return new Outcome(InboundStatus.DUPLICATE, existing.get().getId(), null, "이전 버전", reason);
        }
        if (NEW.equals(request.eventType())) {
            if (existing.isPresent()) {
                throw invalid("reservation.revision", "변경 통보는 아직 받지 않습니다");
            }
            Reservation created = reservationCreateService.createFromOta(command(notif, mapping), actorId);
            return processed(created, null);
        }
        Reservation reservation = existing.orElseThrow(() -> new CustomException(ChannelErrorCode.NO_ORIGINAL));
        return switch (reservation.getStatus()) {
            case CANCELLED -> processed(reservation, "이미 취소된 예약");
            case CHECKED_OUT, NO_SHOW -> processed(reservation, "이미 끝난 예약");
            case IN_HOUSE -> throw new CustomException(ChannelErrorCode.NEEDS_REVIEW);
            case CONFIRMED -> {
                boolean hotelFault = HOTEL_FAULT.equals(notif.cancelReason());
                reservation.updateOtaRevision(notif.revision(), OffsetDateTime.now());
                reservationCancelService.cancelFromOta(reservation, hotelFault,
                        hotelFault ? "StayLink 취소(호텔 사정)" : "StayLink 취소(손님 요청)", actorId);
                yield processed(reservation, null);
            }
        };
    }

    private static Outcome processed(Reservation reservation, String note) {
        return new Outcome(InboundStatus.PROCESSED, reservation.getId(), reservation.getReservationNo(), note, note);
    }

    private static OtaBookingCommand command(ReservationNotifRequest.Reservation notif, MappingRow mapping) {
        Map<LocalDate, Long> amounts = new LinkedHashMap<>();
        notif.nights().stream()
                .sorted(Comparator.comparing(Night::stayDate))
                .forEach(night -> amounts.put(night.stayDate(), night.amount()));
        return new OtaBookingCommand(notif.otaReservationNo(), notif.revision(), mapping.roomTypeId(),
                mapping.ratePlanId(), notif.checkInDate(), notif.checkOutDate(), notif.adults(), notif.children(),
                notif.eta(), notif.specialRequest(), notif.totalAmount(), notif.commissionAmount(), amounts,
                notif.guest().name(), notif.guest().phone(), notif.guest().email(), notif.guest().nationality());
    }

    private long systemUserId() {
        return appUserRepository.findByLoginId(SYSTEM_LOGIN_ID)
                .map(AppUser::getId)
                .orElseThrow(() -> new IllegalStateException("system 계정이 없습니다"));
    }

    private void recordFailure(ReservationNotifRequest request, String payload, CustomException failure) {
        ReservationNotifRequest.Reservation notif = request.reservation();
        ErrorCode errorCode = failure.getErrorCode();
        try {
            transactionTemplate.executeWithoutResult(status -> {
                if (errorCode == ChannelErrorCode.UNMAPPED_PRODUCT) {
                    mappingRepository.insertUnmappedIfAbsent(notif.productCode());
                }
                inboundRepository.saveFailed(request.messageId(), request.eventType(), notif.otaReservationNo(),
                        notif.revision(), payload, failure.getMessage(), errorCode.getStatus().value(),
                        toJson(BaseResponse.fail(errorCode, failure.getMessage(), failure.getDetail())));
            });
        } catch (RuntimeException e) {
            log.error("수신 실패 기록 실패 messageId={}", request.messageId(), e);
        }
    }

    private ReservationNotifRequest parse(byte[] body) {
        try {
            return jsonMapper.readValue(body, ReservationNotifRequest.class);
        } catch (JacksonException e) {
            throw invalid("body", "JSON 형식이 올바르지 않습니다");
        }
    }

    private void validate(ReservationNotifRequest request) {
        List<FieldErrorResponse> errors = new ArrayList<>();
        for (ConstraintViolation<ReservationNotifRequest> violation : validator.validate(request)) {
            errors.add(new FieldErrorResponse(violation.getPropertyPath().toString(), violation.getMessage()));
        }
        if (errors.isEmpty()) {
            checkValues(request, errors);
        }
        if (!errors.isEmpty()) {
            CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
            throw new CustomException(errorCode, errorCode.getMessage(), errors);
        }
    }

    private void checkValues(ReservationNotifRequest request, List<FieldErrorResponse> errors) {
        ReservationNotifRequest.Reservation notif = request.reservation();
        if (!MESSAGE_TYPE.equals(request.messageType())) {
            errors.add(new FieldErrorResponse("messageType", "RESERVATION_NOTIF만 받습니다"));
        }
        if (!NEW.equals(request.eventType()) && !CANCEL.equals(request.eventType())) {
            errors.add(new FieldErrorResponse("eventType", "NEW, CANCEL만 받습니다"));
        }
        if (!hotelSettingService.get().hotelCode().equals(request.hotelCode())) {
            errors.add(new FieldErrorResponse("hotelCode", "이 호텔의 코드가 아닙니다"));
        }
        if (!notif.checkOutDate().isAfter(notif.checkInDate())) {
            errors.add(new FieldErrorResponse("reservation.checkOutDate", "체크아웃은 체크인보다 뒤여야 합니다"));
            return;
        }
        List<LocalDate> stayDates = notif.nights().stream().map(Night::stayDate).sorted().toList();
        if (!stayDates.equals(notif.checkInDate().datesUntil(notif.checkOutDate()).toList())) {
            errors.add(new FieldErrorResponse("reservation.nights", "박별 금액이 기간과 맞지 않습니다"));
        } else if (notif.nights().stream().mapToLong(Night::amount).sum() != notif.totalAmount()) {
            errors.add(new FieldErrorResponse("reservation.totalAmount", "박별 금액 합계가 총액과 다릅니다"));
        }
        if (CANCEL.equals(request.eventType()) && !CANCEL_REASONS.contains(notif.cancelReason())) {
            errors.add(new FieldErrorResponse("reservation.cancelReason", "취소 사유를 보내십시오"));
        }
    }

    private static CustomException unmapped(String productCode) {
        return new CustomException(ChannelErrorCode.UNMAPPED_PRODUCT,
                "StayLink 상품 %s이 PMS 상품과 연결되어 있지 않습니다. OTA에서는 이미 확정된 예약입니다."
                        .formatted(productCode));
    }

    private static CustomException invalid(String field, String message) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return new CustomException(errorCode, errorCode.getMessage(), List.of(new FieldErrorResponse(field, message)));
    }

    private static boolean isLockTimeout(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && LOCK_NOT_AVAILABLE.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private String toJson(Object value) {
        return jsonMapper.writeValueAsString(value);
    }

    public record NotifReply(int status, String body) {
    }

    private record Outcome(InboundStatus status, Long reservationId, String reservationNo, String note,
            String failReason) {
    }
}
