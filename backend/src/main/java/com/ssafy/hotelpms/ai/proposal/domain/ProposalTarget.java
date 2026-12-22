package com.ssafy.hotelpms.ai.proposal.domain;

import java.time.LocalDate;

public record ProposalTarget(ProposalKind kind, String type, Long id, Integer version, LocalDate businessDate) {

    public static ProposalTarget roomAssign(long reservationId, int reservationVersion, LocalDate arrivalDate) {
        return new ProposalTarget(ProposalKind.ROOM_ASSIGN, "RESERVATION", reservationId, reservationVersion,
                arrivalDate);
    }

    public static ProposalTarget hkAssign(long taskId, int taskVersion, LocalDate businessDate) {
        return new ProposalTarget(ProposalKind.HK_ASSIGN, "HOUSEKEEPING_TASK", taskId, taskVersion, businessDate);
    }

    public static ProposalTarget outOfOrder(long roomId, LocalDate businessDate) {
        return new ProposalTarget(ProposalKind.OUT_OF_ORDER, "ROOM", roomId, null, businessDate);
    }

    public static ProposalTarget roomMove(long reservationId, int reservationVersion, LocalDate businessDate) {
        return new ProposalTarget(ProposalKind.ROOM_MOVE, "RESERVATION", reservationId, reservationVersion,
                businessDate);
    }
}
