package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.Preference;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// ② 해석: 특별 요청·선호 메모(가린 값) → 선호 태그. 예약 id별 결과
// 실패하면 Preference.failed()로 물러남(FR-AI1-02)
public interface PreferenceInterpreter {

    Map<Long, Preference> interpret(List<ArrivalRequest> arrivals, UUID batchId, long requestedBy, Instant deadline);
}
