package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalTarget;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Allocation;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAssignPayload;
import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
class RoomAssignProposalWriter {

    static final String SOURCE_FEATURE = "AI-1";
    private static final String AUDIT_TARGET = "AI_PROPOSAL";

    private final AiProposalRepository aiProposalRepository;
    private final AuditLogService auditLogService;
    private final JsonMapper jsonMapper;

    @Transactional
    public int save(LocalDate businessDate, UUID batchId, long requestedBy, List<Allocation> allocations,
            Map<Long, String> reasons, Map<Long, String> roomTypeCodes) {
        int expired = aiProposalRepository.expireRoomAssignOn(businessDate);
        for (Allocation allocation : allocations) {
            expired += aiProposalRepository.expireRoomAssign(allocation.arrival().reservationId());
        }

        for (Allocation allocation : allocations) {
            ArrivalRequest arrival = allocation.arrival();
            RoomAssignPayload payload = RoomAssignPayload.of(allocation, roomTypeCodes.get(arrival.roomTypeId()),
                    requestedBy);
            AiProposal proposal = aiProposalRepository.save(AiProposal.propose(
                    ProposalTarget.roomAssign(arrival.reservationId(), arrival.version(), businessDate),
                    SOURCE_FEATURE, batchId, jsonMapper.writeValueAsString(payload),
                    reasons.get(arrival.reservationId()), null));

            Map<String, Object> after = new LinkedHashMap<>();
            after.put("kind", proposal.getKind().name());
            after.put("batchId", batchId);
            after.put("reservationId", arrival.reservationId());
            after.put("roomId", allocation.room().room().roomId());
            auditLogService.record(new AuditEntry(AuditActor.ai(), AuditAction.CREATE, AUDIT_TARGET,
                    proposal.getId(), null, after, null));
        }
        return expired;
    }
}
