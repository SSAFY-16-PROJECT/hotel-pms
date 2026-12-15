package com.ssafy.hotelpms.operations.guest.dto;

import java.time.OffsetDateTime;
import java.util.List;

// OP-22·OP-23 응답. 연락처·이메일은 가린 값
public record GuestDetailResponse(
        long guestId,
        String nameKo,
        String nameEn,
        String nationality,
        String phone,
        String email,
        boolean otaTempEmail,
        String preferenceMemo,
        int visitCount,
        int version,
        OffsetDateTime createdAt,
        List<GuestReservationItem> reservations) {
}
