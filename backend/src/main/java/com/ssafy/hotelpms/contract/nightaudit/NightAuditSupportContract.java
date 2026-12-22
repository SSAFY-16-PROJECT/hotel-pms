package com.ssafy.hotelpms.contract.nightaudit;

import java.time.LocalDate;
import java.util.List;

public interface NightAuditSupportContract {

    List<ExpiredCase> expireOverbookings(LocalDate stayDate);

    record ExpiredCase(long caseId, String roomTypeCode, LocalDate stayDate, int overCount) {
    }
}
