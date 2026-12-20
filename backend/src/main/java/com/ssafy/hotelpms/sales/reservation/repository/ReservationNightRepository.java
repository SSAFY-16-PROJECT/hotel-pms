package com.ssafy.hotelpms.sales.reservation.repository;

import com.ssafy.hotelpms.sales.reservation.domain.ReservationNight;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationNightId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReservationNightRepository extends JpaRepository<ReservationNight, ReservationNightId> {

    List<ReservationNight> findByIdReservationIdOrderByIdStayDate(long reservationId);
}
