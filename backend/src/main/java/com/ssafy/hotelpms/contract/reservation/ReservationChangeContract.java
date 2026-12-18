package com.ssafy.hotelpms.contract.reservation;

import java.time.LocalDate;

public interface ReservationChangeContract {

    ReservationSummary departEarly(DepartEarlyCommand command);

    ReservationSummary extendStay(ExtendStayCommand command);

    ReservationSummary upgrade(UpgradeCommand command);

    ReservationSummary revertUpgrade(RevertUpgradeCommand command);

    ReservationSummary touchForAssignment(TouchCommand command);

    record DepartEarlyCommand(
            long reservationId,
            LocalDate businessDate,
            long actorId,
            Integer expectedVersion) {
    }

    record ExtendStayCommand(
            long reservationId,
            LocalDate newCheckOutDate,
            LocalDate businessDate,
            long actorId,
            Integer expectedVersion) {
    }

    record UpgradeCommand(
            long reservationId,
            long newRoomTypeId,
            LocalDate businessDate,
            long actorId,
            Integer expectedVersion) {
    }

    record RevertUpgradeCommand(
            long reservationId,
            LocalDate businessDate,
            long actorId,
            Integer expectedVersion) {
    }

    record TouchCommand(
            long reservationId,
            LocalDate businessDate,
            long actorId,
            Integer expectedVersion) {
    }
}
