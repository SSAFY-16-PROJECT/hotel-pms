package com.ssafy.hotelpms.contract.proposal;

import java.time.LocalDate;

public interface ProposalApplier {

    String kind();

    String apply(ApprovedProposal proposal);

    record ApprovedProposal(
            long proposalId,
            String kind,
            String payloadJson,
            LocalDate businessDate,
            long approvedBy) {
    }
}
