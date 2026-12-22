package com.ssafy.hotelpms.operations.nightaudit.service;

import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.NoShowCommand;
import com.ssafy.hotelpms.contract.reservation.ReservationStatusContract.NoShowResult;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingReservations;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.Failure;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.NoShow;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class NoShowStep {

    private static final Logger log = LoggerFactory.getLogger(NoShowStep.class);

    private final ReservationStatusContract reservationStatusContract;
    private final NightAuditCheckService nightAuditCheckService;

    @Transactional(propagation = Propagation.MANDATORY)
    public List<NoShow> apply(ClosingReservations closing, long actorId) {
        Map<Long, String> guestNames = nightAuditCheckService.guestNames(closing.arrivals());
        return closing.arrivals().stream()
                .sorted(Comparator.comparingLong(ReservationView::reservationId))
                .map(reservation -> {
                    NoShowResult result = markNoShow(reservation, closing, actorId);
                    return new NoShow(reservation.reservationId(), reservation.reservationNo(),
                            guestNames.get(reservation.guestId()), result.penaltyAmount(), result.refundAmount());
                })
                .toList();
    }

    private NoShowResult markNoShow(ReservationView reservation, ClosingReservations closing, long actorId) {
        try {
            return reservationStatusContract.markNoShow(
                    new NoShowCommand(reservation.reservationId(), closing.businessDate(), actorId));
        } catch (CustomException e) {
            log.warn("노쇼 처리 실패 reservationNo={}", reservation.reservationNo(), e);
            throw new CustomException(OperationsErrorCode.NA_FAILED, e.getMessage(),
                    Failure.of(e.getMessage(), reservation));
        }
    }
}
