package com.ssafy.hotelpms.operations.nightaudit.dto;

import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.Arrival;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.Cleaning;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.Departure;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.MissingRate;
import java.util.List;

public record PrecheckChangedDetail(List<Departure> departures, List<Arrival> arrivals, List<Cleaning> cleanings,
        List<MissingRate> missingRates) {
}
