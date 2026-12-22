package com.ssafy.hotelpms.operations.nightaudit.dto;

import com.fasterxml.jackson.annotation.JsonRawValue;
import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditRun;
import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditStatus;
import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditTrigger;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

public record NightAuditRunResponse(
        long id,
        LocalDate businessDate,
        NightAuditTrigger triggerType,
        NightAuditStatus status,
        long runById,
        String runByName,
        OffsetDateTime startedAt,
        OffsetDateTime finishedAt,
        int attemptCount,
        String lastError,
        Integer roomsSold,
        Integer availableRooms,
        Long roomRevenue,
        Long penaltyRevenue,
        BigDecimal occupancy,
        Long adr,
        Long revpar,
        @JsonRawValue String result,
        LocalDate newBusinessDate,
        boolean canRetry) {

    public static NightAuditRunResponse of(NightAuditRun run, String runByName) {
        boolean isDone = run.getStatus() == NightAuditStatus.DONE;
        return new NightAuditRunResponse(run.getId(), run.getBusinessDate(), run.getTriggerType(), run.getStatus(),
                run.getRunBy(), runByName, run.getStartedAt(), run.getFinishedAt(), run.getAttemptCount(),
                run.getLastError(), run.getRoomsSold(), run.getAvailableRooms(), run.getRoomRevenue(),
                run.getPenaltyRevenue(), run.getOccupancy(), run.getAdr(), run.getRevpar(), run.getResult(),
                isDone ? run.getBusinessDate().plusDays(1) : null, !isDone);
    }
}
