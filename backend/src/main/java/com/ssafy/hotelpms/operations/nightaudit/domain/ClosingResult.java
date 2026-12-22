package com.ssafy.hotelpms.operations.nightaudit.domain;

import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import java.time.LocalDate;
import java.util.List;

public record ClosingResult(
        List<NoShow> noShows,
        List<PostingError> postingErrors,
        List<ExpiredOverbooking> expiredOverbookings,
        List<ReconcileWarning> reconcileWarnings,
        Failure failure) {

    public static ClosingResult failed(Failure failure) {
        return new ClosingResult(List.of(), List.of(), List.of(), List.of(), failure);
    }

    public record NoShow(long reservationId, String reservationNo, String guestName, long penaltyAmount,
            long refundAmount) {
    }

    public record PostingError(long reservationId, String reservationNo, String message) {
    }

    public record ExpiredOverbooking(long caseId, String roomTypeCode, LocalDate stayDate, int overCount) {
    }

    public record ReconcileWarning(Kind kind, String roomTypeCode, LocalDate stayDate, int expected, int actual) {

        public enum Kind {
            SOLD_COUNT,
            OUT_OF_ORDER_COUNT
        }
    }

    public record Failure(String message, Long reservationId, String reservationNo) {

        public static Failure of(String message, ReservationView reservation) {
            return new Failure(message, reservation.reservationId(), reservation.reservationNo());
        }
    }
}
