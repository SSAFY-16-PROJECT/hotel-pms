package com.ssafy.mockota.ari;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AriUpdateRequest(
        @NotNull UUID messageId,
        @NotBlank String messageType,
        @NotBlank String hotelCode,
        @NotNull Long seq,
        @NotEmpty List<@NotNull @Valid Item> items) {

    public record Item(
            @NotBlank String productCode,
            @NotNull LocalDate stayDate,
            @NotNull @Min(0) Integer available,
            @NotNull @Min(0) Long rate,
            @NotNull Boolean stopSell,
            @NotNull @Min(1) Integer minStay) {
    }
}
