package com.ssafy.hotelpms.operations.guest.dto;

import java.time.LocalDate;

public record GuestListItem(
        long guestId,
        String nameKo,
        String nameEn,
        String guestName,
        String nationality,
        String phone,
        String email,
        boolean otaTempEmail,
        int visitCount,
        LocalDate lastStayDate) {
}
