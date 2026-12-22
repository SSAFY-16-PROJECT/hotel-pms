package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.Preference;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
class FallbackPreferenceInterpreter implements PreferenceInterpreter {

    @Override
    public Map<Long, Preference> interpret(List<ArrivalRequest> arrivals, UUID batchId, long requestedBy,
            Instant deadline) {
        return arrivals.stream().collect(Collectors.toMap(ArrivalRequest::reservationId,
                arrival -> arrival.hasRequestText() ? Preference.failed() : Preference.none(),
                (first, second) -> first));
    }
}
