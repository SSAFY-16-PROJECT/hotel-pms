package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Allocation;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAssignReasons;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

// 정형 문장 이유. LLM 이유(#36)가 생기기 전까지 유일한 구현
@Component
class TemplateReasonWriter implements ReasonWriter {

    @Override
    public Map<Long, String> write(List<Allocation> allocations, UUID batchId, long requestedBy) {
        return allocations.stream().collect(Collectors.toMap(
                allocation -> allocation.arrival().reservationId(), RoomAssignReasons::of));
    }
}
