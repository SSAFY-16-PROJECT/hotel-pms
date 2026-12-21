package com.ssafy.mockota.notif;

import com.ssafy.mockota.notif.OutboundRepository.LogRow;
import java.time.OffsetDateTime;
import java.util.UUID;

public record SendLogResponse(
        long id,
        OffsetDateTime createdAt,
        String eventType,
        String otaReservationNo,
        Integer revision,
        String bookingStatus,
        UUID messageId,
        String trigger,
        Integer attemptNo,
        String messageStatus,
        Integer httpStatus,
        String pmsResult,
        String resultLabel,
        boolean failed,
        String error) {

    public static SendLogResponse of(LogRow row) {
        boolean success = row.httpStatus() != null && row.httpStatus() >= 200 && row.httpStatus() < 300;
        return new SendLogResponse(
                row.id(),
                row.createdAt(),
                row.eventType(),
                row.otaReservationNo(),
                row.revision(),
                row.bookingStatus(),
                row.messageId(),
                row.trigger(),
                row.attemptNo(),
                row.messageStatus(),
                row.httpStatus(),
                row.pmsResult(),
                ResultLabels.of(row),
                !success && !"HOLD".equals(row.trigger()),
                row.error());
    }
}
