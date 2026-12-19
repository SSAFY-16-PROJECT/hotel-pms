package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.Preference;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

// LLM 없이 물러난 결과: 요청 글이 있으면 해석 실패(선호 없음), 없으면 해석할 것 없음
// LLM 해석기(#36)는 이 결과로 물러나고, 생기기 전까지는 이것이 유일한 해석기
@Component
class FallbackPreferenceInterpreter implements PreferenceInterpreter {

    @Override
    public Map<Long, Preference> interpret(List<ArrivalRequest> arrivals, UUID batchId, long requestedBy) {
        return arrivals.stream().collect(Collectors.toMap(ArrivalRequest::reservationId,
                arrival -> arrival.hasRequestText() ? Preference.failed() : Preference.none(),
                (first, second) -> first));
    }
}
