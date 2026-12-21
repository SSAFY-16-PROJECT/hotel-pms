package com.ssafy.hotelpms.operations.nightaudit.domain;

import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.Failure;
import lombok.Getter;

@Getter
public class ClosingFailedException extends RuntimeException {

    private final transient Failure failure;

    public ClosingFailedException(String message, ReservationView reservation) {
        this(message, reservation, null);
    }

    public ClosingFailedException(String message, ReservationView reservation, Throwable cause) {
        super(message + " " + reservation.reservationNo(), cause);
        this.failure = new Failure(message, reservation.reservationId(), reservation.reservationNo());
    }
}
