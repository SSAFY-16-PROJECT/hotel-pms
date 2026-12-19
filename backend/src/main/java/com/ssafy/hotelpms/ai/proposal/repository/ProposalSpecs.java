package com.ssafy.hotelpms.ai.proposal.repository;

import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalKind;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalStatus;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

// AP-04 필터. 빈 값은 조건 없음
public final class ProposalSpecs {

    private ProposalSpecs() {
    }

    public static Specification<AiProposal> matching(ProposalKind kind, Collection<ProposalStatus> statuses,
            LocalDate targetBusinessDate, UUID batchId) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(root.get("status").in(statuses));
            if (kind != null) {
                predicates.add(cb.equal(root.get("kind"), kind));
            }
            if (targetBusinessDate != null) {
                predicates.add(cb.equal(root.get("targetBusinessDate"), targetBusinessDate));
            }
            if (batchId != null) {
                predicates.add(cb.equal(root.get("batchId"), batchId));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    // 처리 시각(만료는 처리자가 없어 만든 시각) 최신 순. 건수 쿼리에는 정렬을 넣지 않음
    public static Specification<AiProposal> latestProcessedFirst() {
        return (root, query, cb) -> {
            if (query != null && query.getResultType() != Long.class && query.getResultType() != long.class) {
                query.orderBy(cb.desc(cb.coalesce(root.get("reviewedAt"), root.get("createdAt"))),
                        cb.desc(root.get("id")));
            }
            return cb.conjunction();
        };
    }
}
