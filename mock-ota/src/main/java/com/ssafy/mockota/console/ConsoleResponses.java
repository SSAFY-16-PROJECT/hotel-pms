package com.ssafy.mockota.console;

import com.ssafy.mockota.notif.SendLogResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public final class ConsoleResponses {

    private ConsoleResponses() {
    }

    public record Settings(
            String hotelCode,
            String pmsNotifUrl,
            boolean signingKeyConfigured,
            BigDecimal commissionRate,
            String bookingMode) {
    }

    public record Product(
            String productCode,
            String name,
            int maxOccupancy,
            String cancelPolicy,
            Integer freeCancelDays,
            boolean active,
            String status,
            LocalDate ariFrom,
            LocalDate ariTo) {
    }

    public record Page<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }

    public record MessageDetail(
            UUID messageId,
            String otaReservationNo,
            String eventType,
            String status,
            int attempts,
            OffsetDateTime nextAttemptAt,
            OffsetDateTime createdAt,
            JsonNode payload,
            List<Send> sends) {
    }

    public record Send(
            long id,
            OffsetDateTime createdAt,
            String trigger,
            Integer attemptNo,
            Integer httpStatus,
            String resultLabel,
            JsonNode responseBody,
            String error) {

        public static Send of(SendLogResponse log, JsonNode responseBody) {
            return new Send(log.id(), log.createdAt(), log.trigger(), log.attemptNo(), log.httpStatus(),
                    log.resultLabel(), responseBody, log.error());
        }
    }
}
