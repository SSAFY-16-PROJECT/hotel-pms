package com.ssafy.hotelpms.ai.assistant.domain;

import java.time.LocalDate;
import java.util.List;

public record RoomMovePayload(
        long reservationId,
        String reservationNo,
        long guestId,
        String reservationStatus,
        long fromRoomId,
        String fromRoomNo,
        LocalDate moveDate,
        LocalDate checkOutDate,
        String cause,
        Long outOfOrderProposalId,
        List<RoomChoice> rooms,
        long requestedBy) {

    public static final String CAUSE_REQUEST = "REQUEST";
    public static final String CAUSE_OUT_OF_ORDER = "OUT_OF_ORDER";

    public record RoomChoice(int rank, long roomId, String roomNo, String roomTypeCode, boolean upgrade) {
    }
}
