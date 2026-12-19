package com.ssafy.hotelpms.ai.proposal.service;

import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalKind;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalStatus;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalDetail;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalItem;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalSummaryResponse;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalSummaryResponse.KindSummary;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalSummaryResponse.LatestBatch;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.ai.proposal.repository.ProposalSpecs;
import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import com.ssafy.hotelpms.common.response.PageResponse;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

// AP-03 건수, AP-04 목록. 읽기 전에 만료 검사(그래서 GET이지만 EXPIRED 쓰기가 있음, FR-AI0-05)
@Service
@RequiredArgsConstructor
public class ProposalQueryService {

    private static final int MAX_PAGE_SIZE = 200;
    private static final List<ProposalStatus> DEFAULT_STATUSES = List.of(ProposalStatus.PROPOSED);

    private final ProposalExpiryService expiryService;
    private final AiProposalRepository aiProposalRepository;
    private final AppUserRepository appUserRepository;
    private final ProposalViews proposalViews;

    public ProposalSummaryResponse summarize() {
        expiryService.expireStale();
        List<AiProposal> proposed = aiProposalRepository.findByStatus(ProposalStatus.PROPOSED);
        Map<Long, String> userNames = requesterNames(proposed);
        List<KindSummary> kinds = Arrays.stream(ProposalKind.values())
                .map(kind -> kindSummary(kind, proposed, userNames))
                .toList();
        return new ProposalSummaryResponse(proposed.size(), kinds);
    }

    public PageResponse<ProposalItem> findProposals(ProposalKind kind, List<ProposalStatus> statuses, LocalDate date,
            UUID batchId, int page, int size) {
        if (page < 0) {
            throw ProposalInputs.invalidField("page", "0 이상으로 입력하십시오");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw ProposalInputs.invalidField("size", "1~" + MAX_PAGE_SIZE + " 사이로 입력하십시오");
        }
        List<ProposalStatus> targetStatuses = statuses == null || statuses.isEmpty() ? DEFAULT_STATUSES : statuses;
        expiryService.expireStale();
        Specification<AiProposal> condition = ProposalSpecs.matching(kind, targetStatuses, date, batchId);
        return targetStatuses.contains(ProposalStatus.PROPOSED)
                ? findOpen(condition, page, size)
                : findProcessed(condition, page, size);
    }

    // 종류 탭: 행이 적어(영업일 하루치) 화면 순서로 정렬한 뒤 자름
    private PageResponse<ProposalItem> findOpen(Specification<AiProposal> condition, int page, int size) {
        List<ProposalItem> items = proposalViews.toItems(aiProposalRepository.findAll(condition)).stream()
                .sorted(SCREEN_ORDER)
                .toList();
        int from = (int) Math.min((long) page * size, items.size());
        int to = Math.min(from + size, items.size());
        int totalPages = (items.size() + size - 1) / size;
        return new PageResponse<>(items.subList(from, to), page, size, items.size(), totalPages);
    }

    // 처리 완료 탭: 처리 시각(없으면 만든 시각) 최신 순, 쌓이므로 DB에서 자름
    private PageResponse<ProposalItem> findProcessed(Specification<AiProposal> condition, int page, int size) {
        return PageResponse.from(
                aiProposalRepository.findAll(condition.and(ProposalSpecs.latestProcessedFirst()),
                        PageRequest.of(page, size)),
                proposalViews::toItems);
    }

    // ROOM_ASSIGN 도착 일시 순, HK_ASSIGN 담당자·순서 순, 나머지 만든 순
    static final Comparator<ProposalItem> SCREEN_ORDER = Comparator
            .comparing((ProposalItem item) -> ProposalKind.valueOf(item.kind()).ordinal())
            .thenComparing(ProposalQueryService::arrivalAt, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(ProposalQueryService::assigneeName, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(ProposalQueryService::seq, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(ProposalItem::createdAt, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(ProposalItem::id);

    private static OffsetDateTime arrivalAt(ProposalItem item) {
        return item.detail() instanceof ProposalDetail.RoomAssign detail ? detail.arrivalAt() : null;
    }

    private static String assigneeName(ProposalItem item) {
        if (item.detail() instanceof ProposalDetail.HkAssign detail) {
            return detail.approvedAssigneeName() != null ? detail.approvedAssigneeName() : detail.assigneeName();
        }
        return null;
    }

    private static Integer seq(ProposalItem item) {
        return item.detail() instanceof ProposalDetail.HkAssign detail ? detail.seq() : null;
    }

    private KindSummary kindSummary(ProposalKind kind, List<AiProposal> proposed, Map<Long, String> userNames) {
        List<AiProposal> ofKind = proposed.stream().filter(p -> p.getKind() == kind).toList();
        LatestBatch latestBatch = ofKind.stream()
                .max(Comparator.comparing(AiProposal::getCreatedAt).thenComparing(AiProposal::getId))
                .map(latest -> new LatestBatch(latest.getBatchId(), latest.getTargetBusinessDate(),
                        (int) proposed.stream().filter(p -> p.getBatchId().equals(latest.getBatchId())).count(),
                        latest.getCreatedAt(), userNames.get(requestedBy(latest))))
                .orElse(null);
        return new KindSummary(kind.name(), ofKind.size(), latestBatch);
    }

    private Map<Long, String> requesterNames(List<AiProposal> proposals) {
        List<Long> ids = proposals.stream().map(this::requestedBy).filter(Objects::nonNull).distinct().toList();
        return appUserRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(AppUser::getId, AppUser::getName, (a, b) -> a));
    }

    private Long requestedBy(AiProposal proposal) {
        return proposalViews.payload(proposal.getPayload()).longValue("requestedBy");
    }
}
