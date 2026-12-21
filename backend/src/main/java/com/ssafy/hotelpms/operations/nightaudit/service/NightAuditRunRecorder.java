package com.ssafy.hotelpms.operations.nightaudit.service;

import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult;
import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditRun;
import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditStatus;
import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditTrigger;
import com.ssafy.hotelpms.operations.nightaudit.repository.NightAuditRunRepository;
import java.time.LocalDate;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class NightAuditRunRecorder {

    private final NightAuditRunRepository nightAuditRunRepository;
    private final JsonMapper jsonMapper;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Attempt start(LocalDate businessDate, NightAuditTrigger trigger, long actorId) {
        NightAuditRun run = withShortWait(() -> {
            nightAuditRunRepository.insertIfAbsent(businessDate, trigger.name(), actorId);
            return nightAuditRunRepository.findByBusinessDateForUpdate(businessDate).orElseThrow();
        });
        if (run.getStatus() == NightAuditStatus.DONE) {
            throw new CustomException(OperationsErrorCode.NA_ALREADY_DONE);
        }
        run.start(trigger, actorId);
        return new Attempt(run.getId(), businessDate, run.getAttemptCount());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(Attempt attempt) {
        NightAuditRun run = withShortWait(() ->
                nightAuditRunRepository.findByBusinessDateForUpdate(attempt.businessDate()).orElseThrow());
        if (!isCurrent(run, attempt)) {
            throw new CustomException(OperationsErrorCode.NA_RUNNING);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void complete(Attempt attempt, ClosingResult result) {
        nightAuditRunRepository.findById(attempt.runId()).orElseThrow()
                .complete(jsonMapper.writeValueAsString(result));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(Attempt attempt, ClosingResult.Failure failure) {
        nightAuditRunRepository.findByBusinessDateForUpdate(attempt.businessDate())
                .filter(run -> isCurrent(run, attempt))
                .ifPresent(run -> run.fail(failure.message(),
                        jsonMapper.writeValueAsString(ClosingResult.failed(failure))));
    }

    private static boolean isCurrent(NightAuditRun run, Attempt attempt) {
        return run.getStatus() == NightAuditStatus.RUNNING && run.getAttemptCount() == attempt.attemptCount();
    }

    private <T> T withShortWait(Supplier<T> work) {
        try {
            nightAuditRunRepository.setLockTimeout("1s");
            T found = work.get();
            nightAuditRunRepository.setLockTimeout("0");
            return found;
        } catch (PessimisticLockingFailureException e) {
            throw new CustomException(OperationsErrorCode.NA_RUNNING);
        }
    }

    public record Attempt(long runId, LocalDate businessDate, int attemptCount) {
    }
}
