package com.ssafy.hotelpms.ai.proposal.domain;

import java.time.LocalDate;

public record ProposalTarget(ProposalKind kind, String type, Long id, Integer version, LocalDate businessDate) {

    public static ProposalTarget roomAssign(long reservationId, int reservationVersion, LocalDate arrivalDate) {
        return new ProposalTarget(ProposalKind.ROOM_ASSIGN, "RESERVATION", reservationId, reservationVersion,
                arrivalDate);
    }
}
