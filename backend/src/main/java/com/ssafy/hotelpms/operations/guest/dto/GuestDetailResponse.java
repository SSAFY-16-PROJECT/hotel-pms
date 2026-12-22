package com.ssafy.hotelpms.operations.guest.dto;

import java.time.OffsetDateTime;
import java.util.List;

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
