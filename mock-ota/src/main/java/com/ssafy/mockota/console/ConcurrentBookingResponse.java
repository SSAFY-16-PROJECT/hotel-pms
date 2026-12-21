package com.ssafy.mockota.console;

import java.util.List;
import java.util.UUID;

public record ConcurrentBookingResponse(int requested, int created, int soldOut, List<Result> results) {

    public record Result(String otaReservationNo, UUID messageId, Integer httpStatus, String resultLabel) {
    }
}
