package com.ssafy.hotelpms.operations.room.dto;

import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.assignment.domain.RoomAssignment;
import java.time.LocalDate;

public record AssignedReservation(
        long reservationId,
        String reservationNo,
        String guestName,
        String status,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        LocalDate assignmentStartDate,
        LocalDate assignmentEndDate) {

    public static AssignedReservation of(RoomAssignment assignment, ReservationView reservation) {
        return new AssignedReservation(
                assignment.getReservationId(),
                reservation == null ? null : reservation.reservationNo(),
                reservation == null ? null : reservation.bookedGuestName(),
                reservation == null ? null : reservation.status(),
                reservation == null ? null : reservation.checkInDate(),
                reservation == null ? null : reservation.checkOutDate(),
                assignment.getStartDate(),
                assignment.getEndDate());
    }
}
