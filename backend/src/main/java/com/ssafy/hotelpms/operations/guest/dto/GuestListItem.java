package com.ssafy.hotelpms.operations.guest.dto;

import java.time.LocalDate;

// OP-21 행. 연락처·이메일은 가린 값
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
