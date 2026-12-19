package com.ssafy.hotelpms.contract.proposal;

import java.time.LocalDate;

public interface ProposalApplier {

    String kind();

    // 승인 트랜잭션 안에서 부름. 돌려주는 값은 적용 결과 한 줄(apply_result, 토스트 문구)
    String apply(ApprovedProposal proposal);

    record ApprovedProposal(
            long proposalId,
            String kind,
            String payloadJson,
            LocalDate businessDate,
            long approvedBy) {
    }
}
