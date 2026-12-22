package com.ssafy.hotelpms.channel.overbooking.service;

import com.ssafy.hotelpms.channel.overbooking.repository.OverbookingCaseJdbcRepository;
import com.ssafy.hotelpms.contract.nightaudit.NightAuditSupportContract;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OverbookingExpiryService implements NightAuditSupportContract {

    private final OverbookingCaseJdbcRepository overbookingCaseJdbcRepository;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<ExpiredCase> expireOverbookings(LocalDate stayDate) {
        overbookingCaseJdbcRepository.recheckAllTypes(stayDate);
        return overbookingCaseJdbcRepository.expireOpen(stayDate);
    }
}
