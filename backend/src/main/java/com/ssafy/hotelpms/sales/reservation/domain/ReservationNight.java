package com.ssafy.hotelpms.sales.reservation.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "reservation_night")
public class ReservationNight {

    @EmbeddedId
    private ReservationNightId id;

    @Column(nullable = false)
    private long roomAmount;

    public static ReservationNight of(long reservationId, LocalDate stayDate, long roomAmount) {
        ReservationNight night = new ReservationNight();
        night.id = new ReservationNightId(reservationId, stayDate);
        night.roomAmount = roomAmount;
        return night;
    }
}
