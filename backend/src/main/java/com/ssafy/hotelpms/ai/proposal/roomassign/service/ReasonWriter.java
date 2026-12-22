package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Allocation;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface ReasonWriter {

    Map<Long, String> write(List<Allocation> allocations, UUID batchId, long requestedBy, Instant deadline);
}
