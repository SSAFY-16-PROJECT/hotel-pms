package com.ssafy.hotelpms.channel.inbound.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public record ReservationNotifRequest(
        @NotNull UUID messageId,
        @NotBlank String messageType,
        @NotBlank String hotelCode,
        @NotBlank String eventType,
        @NotNull @Valid Reservation reservation) {

    public record Reservation(
            @NotBlank @Size(max = 40) String otaReservationNo,
            @NotNull @Min(1) Integer revision,
            @NotBlank @Size(max = 40) String productCode,
            @NotNull LocalDate checkInDate,
            @NotNull LocalDate checkOutDate,
            @NotNull @Min(1) Integer adults,
            @NotNull @Min(0) Integer children,
            LocalTime eta,
            String specialRequest,
            @NotNull @Min(1) Long totalAmount,
            @NotNull @Min(0) Long commissionAmount,
            @NotEmpty List<@NotNull @Valid Night> nights,
            @NotNull @Valid Guest guest,
            String cancelReason) {
    }

    public record Night(
            @NotNull LocalDate stayDate,
            @NotNull @Min(1) Long amount) {
    }

    public record Guest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 30) String phone,
            @Size(max = 100) String email,
            @Pattern(regexp = "[A-Z]{2}") String nationality) {
    }
}
