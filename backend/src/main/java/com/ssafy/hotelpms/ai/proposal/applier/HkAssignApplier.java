package com.ssafy.hotelpms.ai.proposal.applier;

import com.ssafy.hotelpms.ai.exception.AiErrorCode;
import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalKind;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalPayload;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.proposal.ProposalApplier;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.housekeeping.dto.AssignTaskCommand;
import com.ssafy.hotelpms.operations.housekeeping.dto.AssignTaskResponse;
import com.ssafy.hotelpms.operations.housekeeping.service.HousekeepingAssignmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class HkAssignApplier implements ProposalApplier {

    private final HousekeepingAssignmentService housekeepingAssignmentService;
    private final AiProposalRepository aiProposalRepository;
    private final JsonMapper jsonMapper;

    @Override
    public String kind() {
        return ProposalKind.HK_ASSIGN.name();
    }

    @Override
    public String apply(ApprovedProposal approved) {
        ProposalPayload payload = ProposalPayload.of(jsonMapper.readTree(approved.payloadJson()));
        AiProposal proposal = aiProposalRepository.findById(approved.proposalId())
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        Long assigneeId = payload.longValue("assigneeId");
        if (assigneeId == null) {
            throw failed("제안에 담당자가 없습니다.");
        }
        AssignTaskResponse response;
        try {
            response = housekeepingAssignmentService.assign(new AssignTaskCommand(proposal.getTargetId(), assigneeId,
                    approved.approvedBy(), approved.proposalId(), "제안 #" + approved.proposalId()));
        } catch (CustomException e) {
            throw e.getErrorCode() == OperationsErrorCode.NOT_HOUSEKEEPER
                    ? new CustomException(AiErrorCode.ASSIGNEE_NOT_AVAILABLE)
                    : failed(e.getMessage());
        }
        return "%s호 청소를 %s에게 배정했습니다".formatted(response.roomNo(), response.assigneeName());
    }

    private static CustomException failed(String reason) {
        return new CustomException(AiErrorCode.APPLY_FAILED, "적용하지 못했습니다. " + reason);
    }
}
