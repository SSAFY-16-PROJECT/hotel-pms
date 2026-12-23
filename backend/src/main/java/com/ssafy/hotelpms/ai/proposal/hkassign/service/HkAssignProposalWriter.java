package com.ssafy.hotelpms.ai.proposal.hkassign.service;

import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalTarget;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.CleaningJob;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.HkAssignPayload;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.HkAssignment;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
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
class HkAssignProposalWriter {

    static final String SOURCE_FEATURE = "AI-2";
    private static final String AUDIT_TARGET = "AI_PROPOSAL";

    private final AiProposalRepository aiProposalRepository;
    private final AuditLogService auditLogService;
    private final JsonMapper jsonMapper;

    @Transactional
    public int save(LocalDate businessDate, UUID batchId, long requestedBy, List<Draft> drafts) {
        int expired = aiProposalRepository.expireHkAssignOn(businessDate);
        for (Draft draft : drafts) {
            HkAssignment assignment = draft.assignment();
            CleaningJob job = assignment.job();
            AiProposal proposal = aiProposalRepository.save(AiProposal.propose(
                    ProposalTarget.hkAssign(job.taskId(), job.taskVersion(), businessDate), SOURCE_FEATURE, batchId,
                    jsonMapper.writeValueAsString(HkAssignPayload.of(assignment, draft.memoSummary(), requestedBy)),
                    draft.reason(), null));
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("kind", proposal.getKind().name());
            after.put("batchId", batchId);
            after.put("taskId", job.taskId());
            after.put("assigneeId", assignment.assigneeId());
            auditLogService.record(new AuditEntry(AuditActor.ai(), AuditAction.CREATE, AUDIT_TARGET,
                    proposal.getId(), null, after, null));
        }
        return expired;
    }

    record Draft(HkAssignment assignment, String memoSummary, String reason) {
    }
}
