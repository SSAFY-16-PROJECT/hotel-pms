package com.ssafy.hotelpms.operations.guest.dto;

// OP-24 응답(가리지 않은 값)
public record GuestContactResponse(long guestId, String phone, String email) {
}
