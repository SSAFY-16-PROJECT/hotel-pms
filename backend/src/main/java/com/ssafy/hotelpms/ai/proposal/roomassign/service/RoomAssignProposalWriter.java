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

// ⑦ 저장: 옛 제안 만료와 새 제안 넣기를 한 트랜잭션에서(AP-01, FR-AI0-05)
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
        // 이 영업일 제안 + 같은 예약에 남아 있는 다른 날 제안(같은 대상 PROPOSED는 하나, ai_proposal_one_open)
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
