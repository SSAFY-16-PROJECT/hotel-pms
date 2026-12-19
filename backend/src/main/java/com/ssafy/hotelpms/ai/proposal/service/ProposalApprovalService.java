package com.ssafy.hotelpms.ai.proposal.service;

import com.ssafy.hotelpms.ai.exception.AiErrorCode;
import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalKind;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalPayload;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalStatus;
import com.ssafy.hotelpms.ai.proposal.dto.ApproveRequest;
import com.ssafy.hotelpms.ai.proposal.dto.ApproveResponse;
import com.ssafy.hotelpms.ai.proposal.dto.BulkApproveResponse;
import com.ssafy.hotelpms.ai.proposal.dto.BulkApproveResponse.Result;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalItem;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.ai.proposal.repository.ProposalSpecs;
import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.auth.domain.Role;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.exception.ErrorCode;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.proposal.ProposalApplier;
import com.ssafy.hotelpms.contract.proposal.ProposalApplier.ApprovedProposal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

// 승인(AP-06, AP-07). 건마다 트랜잭션 하나: 조건부 UPDATE → 다시 검사 → 적용기(계약 ⑩) → APPLIED (D-37)
@Service
public class ProposalApprovalService {

    private static final Logger log = LoggerFactory.getLogger(ProposalApprovalService.class);
    private static final String AUDIT_TARGET = "AI_PROPOSAL";
    private static final String SUCCESS = "SUCCESS";
    // 승인할 값 문제: 단건 승인은 PROPOSED로 두어 다른 값을 고르게 함
    private static final Set<ErrorCode> VALUE_PROBLEMS = Set.of(AiErrorCode.ROOM_TAKEN,
            AiErrorCode.ROOM_NOT_ELIGIBLE, AiErrorCode.ASSIGNEE_NOT_AVAILABLE);

    private final Map<String, ProposalApplier> appliers;
    private final ProposalExpiryService expiryService;
    private final AiProposalRepository aiProposalRepository;
    private final AppUserRepository appUserRepository;
    private final ProposalViews proposalViews;
    private final HotelSettingService hotelSettingService;
    private final AuditLogService auditLogService;
    private final JsonMapper jsonMapper;
    private final TransactionTemplate transactionTemplate;

    public ProposalApprovalService(List<ProposalApplier> appliers, ProposalExpiryService expiryService,
            AiProposalRepository aiProposalRepository, AppUserRepository appUserRepository,
            ProposalViews proposalViews, HotelSettingService hotelSettingService, AuditLogService auditLogService,
            JsonMapper jsonMapper, PlatformTransactionManager transactionManager) {
        this.appliers = appliers.stream().collect(Collectors.toMap(ProposalApplier::kind, Function.identity()));
        this.expiryService = expiryService;
        this.aiProposalRepository = aiProposalRepository;
        this.appUserRepository = appUserRepository;
        this.proposalViews = proposalViews;
        this.hotelSettingService = hotelSettingService;
        this.auditLogService = auditLogService;
        this.jsonMapper = jsonMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    // AP-06 한 건 승인. 승인할 값 문제(I003·I004·I006)는 PROPOSED로 남김
    public ApproveResponse approve(long proposalId, long actorId, ApproveRequest request) {
        ApproveRequest values = request == null ? ApproveRequest.EMPTY : request;
        AiProposal applied = approveOne(proposalId, actorId, values, true);
        return new ApproveResponse(applied.getId(), applied.getStatus().name(),
                applied.getApprovedPayload() != null, applied.getApplyResult(), nextProposalId(applied));
    }

    // AP-07 여러 건 승인: 건마다 AP-06과 같은 트랜잭션을 따로. 한 건이 실패해도 계속(D-37)
    public BulkApproveResponse approveAll(List<Long> proposalIds, long actorId) {
        List<Result> results = new ArrayList<>();
        for (long proposalId : proposalIds) {
            results.add(approveForBulk(proposalId, actorId));
        }
        int appliedCount = (int) results.stream().filter(result -> SUCCESS.equals(result.code())).count();
        return new BulkApproveResponse(appliedCount, results.size() - appliedCount, results);
    }

    // 승인할 값 문제(I003·I004)도 APPLY_FAILED로 남김(AI-01 화면 규칙)
    private Result approveForBulk(long proposalId, long actorId) {
        try {
            AiProposal applied = approveOne(proposalId, actorId, ApproveRequest.EMPTY, false);
            return new Result(proposalId, applied.getStatus().name(), SUCCESS, applied.getApplyResult());
        } catch (CustomException e) {
            String status = aiProposalRepository.findById(proposalId)
                    .map(proposal -> proposal.getStatus().name())
                    .orElse(null);
            return new Result(proposalId, status, e.getErrorCode().getCode(), e.getMessage());
        }
    }

    // AP-06·AP-07 공통. 실패는 CustomException으로 던짐(상태 기록은 끝난 뒤)
    AiProposal approveOne(long proposalId, long actorId, ApproveRequest values, boolean keepOnValueProblem) {
        AiProposal proposal = find(proposalId);
        if (expiryService.expireIfStale(proposalId) || proposal.getStatus() == ProposalStatus.EXPIRED) {
            throw new CustomException(AiErrorCode.PROPOSAL_EXPIRED);
        }
        if (proposal.getStatus() != ProposalStatus.PROPOSED) {
            throw new CustomException(AiErrorCode.PROPOSAL_ALREADY_PROCESSED);
        }
        String approvedPayload = approvedPayload(proposal, values);
        try {
            transactionTemplate.executeWithoutResult(status -> applyInTransaction(proposalId, actorId, approvedPayload));
        } catch (CustomException e) {
            throw afterRollback(proposalId, actorId, approvedPayload, e, keepOnValueProblem);
        } catch (RuntimeException e) {
            log.error("제안 #{} 적용 중 예상하지 못한 오류", proposalId, e);
            throw afterRollback(proposalId, actorId, approvedPayload,
                    new CustomException(AiErrorCode.APPLY_FAILED), keepOnValueProblem);
        }
        return find(proposalId);
    }

    private void applyInTransaction(long proposalId, long actorId, String approvedPayload) {
        if (aiProposalRepository.approve(proposalId, actorId, approvedPayload) == 0) {
            throw new CustomException(AiErrorCode.PROPOSAL_ALREADY_PROCESSED);
        }
        AiProposal proposal = find(proposalId);
        // 다시 검사: 조건부 UPDATE와 만료 검사 사이에 대상이 바뀌었을 수 있음
        if (expiryService.isStale(proposal)) {
            throw new CustomException(AiErrorCode.PROPOSAL_EXPIRED);
        }
        ProposalApplier applier = appliers.get(proposal.getKind().name());
        if (applier == null) {
            throw new CustomException(AiErrorCode.APPLY_FAILED, "적용하지 못했습니다. 아직 적용할 수 없는 종류입니다.");
        }
        String result = applier.apply(new ApprovedProposal(proposalId, proposal.getKind().name(),
                merged(proposal), hotelSettingService.get().currentBusinessDate(), actorId));
        aiProposalRepository.markApplied(proposalId, result);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", ProposalStatus.APPLIED.name());
        after.put("approvedPayload", approvedPayload == null ? null : jsonMapper.readTree(approvedPayload));
        after.put("applyResult", result);
        auditLogService.record(new AuditEntry(AuditActor.user(actorId), AuditAction.APPROVE, AUDIT_TARGET,
                proposalId, null, after, "제안 #" + proposalId));
    }

    // 롤백 뒤: 대상이 바뀌었으면 만료(I002), 승인할 값 문제면 그대로, 나머지는 별도 트랜잭션으로 APPLY_FAILED
    private CustomException afterRollback(long proposalId, long actorId, String approvedPayload, CustomException e,
            boolean keepOnValueProblem) {
        if (e.getErrorCode() == AiErrorCode.PROPOSAL_ALREADY_PROCESSED) {
            return e;
        }
        if (expiryService.expireIfStale(proposalId)) {
            return new CustomException(AiErrorCode.PROPOSAL_EXPIRED);
        }
        if (keepOnValueProblem && VALUE_PROBLEMS.contains(e.getErrorCode())) {
            return e;
        }
        transactionTemplate.executeWithoutResult(status ->
                aiProposalRepository.markApplyFailed(proposalId, actorId, approvedPayload, e.getMessage()));
        return e;
    }

    // D-43: 호실(객실 배정·객실 변경), 담당자(청소 배정)만. 원래 값과 같으면 고치지 않은 것
    private String approvedPayload(AiProposal proposal, ApproveRequest values) {
        ProposalKind kind = proposal.getKind();
        boolean roomEditable = kind == ProposalKind.ROOM_ASSIGN || kind == ProposalKind.ROOM_MOVE;
        boolean assigneeEditable = kind == ProposalKind.HK_ASSIGN;
        if ((values.roomId() != null && !roomEditable) || (values.assigneeId() != null && !assigneeEditable)) {
            throw new CustomException(AiErrorCode.NOT_EDITABLE);
        }
        ProposalPayload payload = proposalViews.payload(proposal.getPayload());
        ObjectNode approved = jsonMapper.createObjectNode();
        if (values.roomId() != null && !values.roomId().equals(firstRoomId(payload))) {
            approved.put("roomId", values.roomId());
        }
        if (values.assigneeId() != null && !values.assigneeId().equals(payload.longValue("assigneeId"))) {
            requireHousekeeper(values.assigneeId());
            approved.put("assigneeId", values.assigneeId());
        }
        return approved.isEmpty() ? null : jsonMapper.writeValueAsString(approved);
    }

    private void requireHousekeeper(long assigneeId) {
        boolean available = appUserRepository.findById(assigneeId)
                .filter(user -> user.getRole() == Role.HOUSEKEEPING && user.isActive())
                .isPresent();
        if (!available) {
            throw new CustomException(AiErrorCode.ASSIGNEE_NOT_AVAILABLE);
        }
    }

    private static Long firstRoomId(ProposalPayload payload) {
        List<ProposalPayload> rooms = payload.list("rooms");
        return rooms.isEmpty() ? null : rooms.getFirst().longValue("roomId");
    }

    // 적용기에 넘기는 값: payload에 approved_payload를 덮음(10 5.1)
    private String merged(AiProposal proposal) {
        JsonNode payload = jsonMapper.readTree(proposal.getPayload());
        if (proposal.getApprovedPayload() != null && payload instanceof ObjectNode object) {
            object.setAll((ObjectNode) jsonMapper.readTree(proposal.getApprovedPayload()));
        }
        return jsonMapper.writeValueAsString(payload);
    }

    // 승인한 제안 다음 행. 마지막이면 앞쪽 첫 행
    private Long nextProposalId(AiProposal applied) {
        List<AiProposal> rows = new ArrayList<>(aiProposalRepository.findAll(ProposalSpecs.matching(
                applied.getKind(), List.of(ProposalStatus.PROPOSED), applied.getTargetBusinessDate(), null)));
        if (rows.isEmpty()) {
            return null;
        }
        rows.add(applied);
        List<ProposalItem> ordered = proposalViews.toItems(rows).stream()
                .sorted(ProposalQueryService.SCREEN_ORDER)
                .toList();
        int position = ordered.stream().map(ProposalItem::id).toList().indexOf(applied.getId());
        return ordered.stream()
                .skip(position + 1L)
                .findFirst()
                .or(() -> ordered.stream().filter(item -> !Objects.equals(item.id(), applied.getId())).findFirst())
                .map(ProposalItem::id)
                .orElse(null);
    }

    private AiProposal find(long proposalId) {
        return aiProposalRepository.findById(proposalId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
    }
}
