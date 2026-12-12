package com.ssafy.hotelpms.contract.reservation;

import java.time.LocalDate;
import java.util.List;

public interface NightRateContract {

    List<NightRate> findNightRates(long reservationId);

    record NightRate(LocalDate stayDate, long roomAmount) {
    }
}
