package com.ssafy.hotelpms.ai.proposal.controller;

import com.ssafy.hotelpms.ai.proposal.domain.ProposalKind;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalStatus;
import com.ssafy.hotelpms.ai.proposal.dto.ApproveRequest;
import com.ssafy.hotelpms.ai.proposal.dto.ApproveResponse;
import com.ssafy.hotelpms.ai.proposal.dto.BulkApproveRequest;
import com.ssafy.hotelpms.ai.proposal.dto.BulkApproveResponse;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalDetailResponse;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalItem;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalSummaryResponse;
import com.ssafy.hotelpms.ai.proposal.dto.RejectRequest;
import com.ssafy.hotelpms.ai.proposal.dto.RejectResponse;
import com.ssafy.hotelpms.ai.proposal.service.ProposalApprovalService;
import com.ssafy.hotelpms.ai.proposal.service.ProposalDetailService;
import com.ssafy.hotelpms.ai.proposal.service.ProposalQueryService;
import com.ssafy.hotelpms.ai.proposal.service.ProposalRejectService;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.auth.resolver.CurrentUser;
import com.ssafy.hotelpms.common.response.BaseResponse;
import com.ssafy.hotelpms.common.response.PageResponse;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// 승인함(AI-01). 관리자만
@RestController
@RequestMapping("/api/proposals")
@RequiredArgsConstructor
public class ProposalController {

    private final ProposalQueryService proposalQueryService;
    private final ProposalDetailService proposalDetailService;
    private final ProposalApprovalService proposalApprovalService;
    private final ProposalRejectService proposalRejectService;

    @GetMapping("/summary")
    public BaseResponse<ProposalSummaryResponse> summarize() {
        return BaseResponse.success(proposalQueryService.summarize());
    }

    // 없는 kind·status 값은 변환 오류로 C002
    @GetMapping
    public BaseResponse<PageResponse<ProposalItem>> findProposals(
            @RequestParam(required = false) ProposalKind kind,
            @RequestParam(required = false) List<ProposalStatus> status,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate date,
            @RequestParam(required = false) UUID batchId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return BaseResponse.success(proposalQueryService.findProposals(kind, status, date, batchId, page, size));
    }

    @GetMapping("/{id}")
    public BaseResponse<ProposalDetailResponse> findProposal(@PathVariable long id) {
        return BaseResponse.success(proposalDetailService.findProposal(id));
    }

    @PostMapping("/{id}/approve")
    public BaseResponse<ApproveResponse> approve(@CurrentUser LoginUser user, @PathVariable long id,
            @RequestBody(required = false) ApproveRequest request) {
        return BaseResponse.success(proposalApprovalService.approve(id, user.id(), request));
    }

    @PostMapping("/approve")
    public BaseResponse<BulkApproveResponse> approveAll(@CurrentUser LoginUser user,
            @RequestBody @Valid BulkApproveRequest request) {
        return BaseResponse.success(proposalApprovalService.approveAll(request.ids(), user.id()));
    }

    @PostMapping("/reject")
    public BaseResponse<RejectResponse> reject(@CurrentUser LoginUser user, @RequestBody @Valid RejectRequest request) {
        return BaseResponse.success(proposalRejectService.reject(user.id(), request));
    }
}
