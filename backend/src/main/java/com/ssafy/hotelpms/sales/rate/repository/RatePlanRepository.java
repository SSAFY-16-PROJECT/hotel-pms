package com.ssafy.hotelpms.sales.rate.repository;

import com.ssafy.hotelpms.sales.rate.domain.RatePlan;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RatePlanRepository extends JpaRepository<RatePlan, Long> {

    List<RatePlan> findAllByOrderByIdAsc();

    boolean existsByCode(String code);
}
