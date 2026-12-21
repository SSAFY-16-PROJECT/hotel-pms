package com.ssafy.mockota.booking;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record BookingCancelRequest(
        @Pattern(regexp = "GUEST_REQUEST|HOTEL_FAULT") String reason,
        @NotNull Integer revision) {

    public String reasonOrDefault() {
        return reason == null ? "GUEST_REQUEST" : reason;
    }
}
