package com.ssafy.hotelpms.ai.proposal.service;

import com.ssafy.hotelpms.ai.exception.AiErrorCode;
import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalStatus;
import com.ssafy.hotelpms.ai.proposal.domain.RejectReason;
import com.ssafy.hotelpms.ai.proposal.dto.RejectRequest;
import com.ssafy.hotelpms.ai.proposal.dto.RejectResponse;
import com.ssafy.hotelpms.ai.proposal.dto.RejectResponse.Skipped;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// AP-08 거절. 건마다 만료 검사 → 조건부 UPDATE(PROPOSED일 때만). 데이터는 바뀌지 않음(FR-AI0-03)
@Service
public class ProposalRejectService {

    private static final String AUDIT_TARGET = "AI_PROPOSAL";

    private final ProposalExpiryService expiryService;
    private final AiProposalRepository aiProposalRepository;
    private final AuditLogService auditLogService;
    private final TransactionTemplate transactionTemplate;

    public ProposalRejectService(ProposalExpiryService expiryService, AiProposalRepository aiProposalRepository,
            AuditLogService auditLogService, PlatformTransactionManager transactionManager) {
        this.expiryService = expiryService;
        this.aiProposalRepository = aiProposalRepository;
        this.auditLogService = auditLogService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public RejectResponse reject(long actorId, RejectRequest request) {
        String memo = request.memo() == null || request.memo().isBlank() ? null : request.memo().strip();
        if (request.reason() == RejectReason.OTHER && memo == null) {
            throw ProposalInputs.invalidField("memo", "기타 사유를 입력하십시오");
        }
        String reasonText = memo == null ? request.reason().getLabel() : request.reason().getLabel() + " · " + memo;
        int rejectedCount = 0;
        List<Skipped> skipped = new ArrayList<>();
        for (long proposalId : request.ids()) {
            Optional<Skipped> result = rejectOne(proposalId, actorId, request.reason(), memo, reasonText);
            if (result.isPresent()) {
                skipped.add(result.get());
            } else {
                rejectedCount++;
            }
        }
        return new RejectResponse(rejectedCount, skipped);
    }

    private Optional<Skipped> rejectOne(long proposalId, long actorId, RejectReason reason, String memo,
            String reasonText) {
        if (aiProposalRepository.findById(proposalId).isEmpty()) {
            return Optional.of(new Skipped(proposalId, null, CommonErrorCode.NOT_FOUND.getCode()));
        }
        if (expiryService.expireIfStale(proposalId)) {
            return Optional.of(new Skipped(proposalId, ProposalStatus.EXPIRED.name(),
                    AiErrorCode.PROPOSAL_EXPIRED.getCode()));
        }
        Boolean rejected = transactionTemplate.execute(status -> {
            if (aiProposalRepository.reject(proposalId, actorId, "거절: " + reasonText) == 0) {
                return false;
            }
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("status", ProposalStatus.REJECTED.name());
            after.put("reason", reason.name());
            after.put("memo", memo);
            auditLogService.record(new AuditEntry(AuditActor.user(actorId), AuditAction.REJECT, AUDIT_TARGET,
                    proposalId, null, after, reasonText));
            return true;
        });
        if (Boolean.TRUE.equals(rejected)) {
            return Optional.empty();
        }
        ProposalStatus current = aiProposalRepository.findById(proposalId).map(AiProposal::getStatus).orElse(null);
        String code = current == ProposalStatus.EXPIRED
                ? AiErrorCode.PROPOSAL_EXPIRED.getCode()
                : AiErrorCode.PROPOSAL_ALREADY_PROCESSED.getCode();
        return Optional.of(new Skipped(proposalId, current == null ? null : current.name(), code));
    }
}
