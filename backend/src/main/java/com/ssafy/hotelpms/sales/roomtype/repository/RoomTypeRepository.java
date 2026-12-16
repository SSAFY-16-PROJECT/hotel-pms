package com.ssafy.hotelpms.sales.roomtype.repository;

import com.ssafy.hotelpms.sales.roomtype.domain.RoomType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoomTypeRepository extends JpaRepository<RoomType, Long> {

    List<RoomType> findAllByOrderByRankAsc();

    boolean existsByCode(String code);

    boolean existsByRank(short rank);
}
