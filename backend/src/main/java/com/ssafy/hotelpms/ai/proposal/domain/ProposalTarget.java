package com.ssafy.hotelpms.ai.proposal.domain;

import java.time.LocalDate;

// 제안 대상(10 5.1 표): 종류, 대상 종류·id, 만들 때 버전, 대상 영업일
public record ProposalTarget(ProposalKind kind, String type, Long id, Integer version, LocalDate businessDate) {

    public static ProposalTarget roomAssign(long reservationId, int reservationVersion, LocalDate arrivalDate) {
        return new ProposalTarget(ProposalKind.ROOM_ASSIGN, "RESERVATION", reservationId, reservationVersion,
                arrivalDate);
    }
}
