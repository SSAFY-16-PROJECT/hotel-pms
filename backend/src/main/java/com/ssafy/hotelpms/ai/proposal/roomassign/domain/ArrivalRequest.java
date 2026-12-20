package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

// 자동 배정 입력 한 건(AI-1 입력). 자유 텍스트는 연락처를 가린 값, 이름·연락처는 두지 않음(BR-12)
public record ArrivalRequest(
        long reservationId,
        String reservationNo,
        long guestId,
        long bookedRoomTypeId,
        long roomTypeId,
        LocalDate checkInDate,
        LocalDate checkOutDate,
        int guests,
        LocalTime eta,
        OffsetDateTime arrivalAt,
        String specialRequest,
        String preferenceMemo,
        boolean revisit,
        int version) {

    public boolean hasRequestText() {
        return isPresent(specialRequest) || isPresent(preferenceMemo);
    }

    private static boolean isPresent(String text) {
        return text != null && !text.isBlank();
    }
}
