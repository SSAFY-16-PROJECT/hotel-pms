package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.Preference;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface PreferenceInterpreter {

    Map<Long, Preference> interpret(List<ArrivalRequest> arrivals, UUID batchId, long requestedBy, Instant deadline);
}
