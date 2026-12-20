package com.ssafy.hotelpms.contract.reservation;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface NightRateContract {

    List<NightRate> findNightRates(long reservationId);

    Map<Long, List<NightRate>> findNightRates(Collection<Long> reservationIds);

    record NightRate(LocalDate stayDate, long roomAmount) {
    }
}
