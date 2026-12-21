package com.ssafy.hotelpms.sales.reservation.repository;

import com.ssafy.hotelpms.sales.reservation.domain.Reservation;
import com.ssafy.hotelpms.sales.reservation.domain.ReservationSource;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    Optional<Reservation> findByIdempotencyKey(String idempotencyKey);

    Optional<Reservation> findByReservationNo(String reservationNo);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Reservation r WHERE r.id = :id")
    Optional<Reservation> findByIdForUpdate(@Param("id") long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Reservation r WHERE r.source = :source AND r.otaReservationNo = :otaReservationNo")
    Optional<Reservation> findByOtaReservationNoForUpdate(@Param("source") ReservationSource source,
            @Param("otaReservationNo") String otaReservationNo);
}
