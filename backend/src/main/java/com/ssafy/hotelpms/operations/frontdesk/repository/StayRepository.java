package com.ssafy.hotelpms.operations.frontdesk.repository;

import com.ssafy.hotelpms.operations.frontdesk.domain.Stay;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StayRepository extends JpaRepository<Stay, Long> {
}
