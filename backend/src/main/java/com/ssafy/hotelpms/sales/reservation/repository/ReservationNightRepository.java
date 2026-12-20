package com.ssafy.hotelpms.sales.reservation.repository;

import com.ssafy.hotelpms.sales.reservation.domain.ReservationNight;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationNightId;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReservationNightRepository extends JpaRepository<ReservationNight, ReservationNightId> {
}
