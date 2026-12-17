package com.ssafy.hotelpms.sales.rate.service;

import com.ssafy.hotelpms.sales.rate.dto.RatePlanResponse;
import com.ssafy.hotelpms.sales.rate.repository.RatePlanRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RatePlanService {

    private final RatePlanRepository ratePlanRepository;

    @Transactional(readOnly = true)
    public List<RatePlanResponse> findRatePlans() {
        return ratePlanRepository.findAllByOrderByIdAsc().stream()
                .map(RatePlanResponse::from)
                .toList();
    }
}
