package com.ssafy.hotelpms.ai.proposal.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

// AP-04 detail: 종류별 표시 값(10 5.3). 게스트 이름은 서버가 붙임(LLM에는 가지 않음)
public sealed interface ProposalDetail {

    record RoomRef(long roomId, String roomNo) {
    }

    record RoomAssign(
            Long reservationId,
            String reservationNo,
            Long guestId,
            String guestName,
            String roomTypeCode,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            LocalTime eta,
            OffsetDateTime arrivalAt,
            String specialRequest,
            Long roomId,
            String roomNo,
            List<RoomRef> alternatives,
            String check,
            String upgradeTypeCode,
            Boolean preferenceParsed,
            String approvedRoomNo) implements ProposalDetail {
    }

    record HkAssign(
            Long taskId,
            Long roomId,
            String roomNo,
            Integer floor,
            String taskType,
            String priority,
            Long assigneeId,
            String assigneeName,
            Integer seq,
            String memoSummary,
            String approvedAssigneeName) implements ProposalDetail {
    }

    record OutOfOrder(
            Long roomId,
            String roomNo,
            String roomTypeCode,
            LocalDate startDate,
            LocalDate endDate,
            LocalDate resumeDate,
            String outReason,
            int affectedCount,
            List<AffectedReservation> affectedReservations) implements ProposalDetail {
    }

    record AffectedReservation(
            Long reservationId,
            String reservationNo,
            String guestName,
            String status,
            Long roomMoveProposalId) {
    }

    record RoomMove(
            Long reservationId,
            String reservationNo,
            Long guestId,
            String guestName,
            String reservationStatus,
            Long fromRoomId,
            String fromRoomNo,
            Long roomId,
            String roomNo,
            List<RoomRef> alternatives,
            LocalDate moveDate,
            LocalDate checkOutDate,
            Integer remainingNights,
            String cause,
            String approvedRoomNo) implements ProposalDetail {
    }
}
