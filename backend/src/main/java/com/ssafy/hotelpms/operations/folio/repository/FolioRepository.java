package com.ssafy.hotelpms.operations.folio.repository;

import com.ssafy.hotelpms.operations.folio.domain.Folio;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FolioRepository extends JpaRepository<Folio, Long> {

    Optional<Folio> findByReservationId(long reservationId);

    List<Folio> findByReservationIdIn(Collection<Long> reservationIds);

    // 항목 추가·체크아웃 때 잠금(BR-07, BR-19)
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM Folio f WHERE f.reservationId = :reservationId")
    Optional<Folio> findByReservationIdForUpdate(@Param("reservationId") long reservationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM Folio f WHERE f.reservationId IN :reservationIds ORDER BY f.id")
    List<Folio> findByReservationIdsForUpdate(@Param("reservationIds") Collection<Long> reservationIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM Folio f WHERE f.id = :id")
    Optional<Folio> findByIdForUpdate(@Param("id") long id);
}
