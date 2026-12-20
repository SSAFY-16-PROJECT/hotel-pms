package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Allocation;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAssignReasons;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

// 정형 문장 이유. LLM 이유(LlmReasonWriter)가 이 결과에서 시작해 받은 문장만 덮어씀
@Component
class TemplateReasonWriter implements ReasonWriter {

    @Override
    public Map<Long, String> write(List<Allocation> allocations, UUID batchId, long requestedBy,
            Instant deadline) {
        return allocations.stream().collect(Collectors.toMap(
                allocation -> allocation.arrival().reservationId(), RoomAssignReasons::of));
    }
}
