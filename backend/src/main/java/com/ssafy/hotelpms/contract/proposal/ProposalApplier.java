package com.ssafy.hotelpms.contract.proposal;

import java.time.LocalDate;

public interface ProposalApplier {

    String kind();

    void apply(ApprovedProposal proposal);

    record ApprovedProposal(
            long proposalId,
            String kind,
            String payloadJson,
            LocalDate businessDate,
            long approvedBy) {
    }
}
