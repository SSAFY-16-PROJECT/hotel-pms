package com.ssafy.hotelpms.sales.reservation.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "reservation_no_counter")
public class ReservationNoCounter {

    @Id
    private LocalDate issueDate;

    @Column(nullable = false)
    private int lastNo;
}
