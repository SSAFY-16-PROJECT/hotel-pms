package com.ssafy.hotelpms.sales.reservation.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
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
}
