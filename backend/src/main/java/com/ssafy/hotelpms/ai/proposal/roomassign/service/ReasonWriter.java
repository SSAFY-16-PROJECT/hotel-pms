package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Allocation;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// ⑥ 이유: 예약 id별 한 줄. 실패하면 정형 문장으로 물러남(AP-01 ④)
public interface ReasonWriter {

    Map<Long, String> write(List<Allocation> allocations, UUID batchId, long requestedBy, Instant deadline);
}
