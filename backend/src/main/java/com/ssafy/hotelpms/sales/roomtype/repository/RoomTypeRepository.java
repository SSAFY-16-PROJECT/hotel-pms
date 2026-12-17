package com.ssafy.hotelpms.sales.roomtype.repository;

import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomTypeRepository extends JpaRepository<RoomType, Long> {

    List<RoomType> findAllByOrderByRankAsc();

    Optional<RoomType> findByCode(String code);

    boolean existsByCode(String code);

    boolean existsByRank(short rank);

    boolean existsByRankAndIdNot(short rank, long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM RoomType t WHERE t.id = :id")
    Optional<RoomType> findByIdForUpdate(@Param("id") long id);
}
