package com.ssafy.hotelpms.operations.nightaudit.service;

import com.ssafy.hotelpms.ai.proposal.service.ProposalExpiryService;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.auth.domain.AppUser;
import com.ssafy.hotelpms.common.auth.repository.AppUserRepository;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.nightaudit.NightAuditSupportContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingReservations;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.ExpiredOverbooking;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.Failure;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.NoShow;
import com.ssafy.hotelpms.operations.nightaudit.domain.ClosingResult.PostingError;
import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditRun;
import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditStatus;
import com.ssafy.hotelpms.operations.nightaudit.domain.NightAuditTrigger;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditRunResponse;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.Cleaning;
import com.ssafy.hotelpms.operations.nightaudit.dto.NightAuditStatusResponse.MissingRate;
import com.ssafy.hotelpms.operations.nightaudit.dto.PrecheckChangedDetail;
import com.ssafy.hotelpms.operations.nightaudit.dto.RunNightAuditRequest;
import com.ssafy.hotelpms.operations.nightaudit.repository.NightAuditRunRepository;
import com.ssafy.hotelpms.operations.nightaudit.service.NightAuditRunRecorder.Attempt;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class NightAuditRunService {

    private static final Logger log = LoggerFactory.getLogger(NightAuditRunService.class);

    private final NightAuditCheckService nightAuditCheckService;
    private final NightAuditRunRecorder nightAuditRunRecorder;
    private final NightAuditGuard nightAuditGuard;
    private final NoShowStep noShowStep;
    private final RoomChargeStep roomChargeStep;
    private final HousekeepingStep housekeepingStep;
    private final ReconcileStep reconcileStep;
    private final NightAuditSupportContract nightAuditSupportContract;
    private final ProposalExpiryService proposalExpiryService;
    private final HotelSettingService hotelSettingService;
    private final NightAuditRunRepository nightAuditRunRepository;
    private final AppUserRepository appUserRepository;
    private final TransactionTemplate transactionTemplate;

    public NightAuditRunResponse run(RunNightAuditRequest request, long actorId) {
        LocalDate businessDate = request.businessDate();
        checkNotClosed(businessDate);
        if (nightAuditGuard.isRunning()) {
            throw new CustomException(OperationsErrorCode.NA_RUNNING);
        }
        precheck(businessDate, request.noShowReservationIds());

        Attempt attempt = nightAuditRunRecorder.start(businessDate, NightAuditTrigger.MANUAL, actorId);
        try {
            transactionTemplate.executeWithoutResult(status ->
                    close(attempt, request.noShowReservationIds(), actorId));
        } catch (CustomException e) {
            if (e.getDetail() instanceof Failure failure) {
                log.warn("일 마감 실패 businessDate={} reservationNo={}", businessDate, failure.reservationNo(), e);
                throw failed(attempt, failure);
            }
            if (e.getErrorCode() != OperationsErrorCode.NA_RUNNING) {
                nightAuditRunRecorder.fail(attempt, new Failure(e.getMessage(), null, null));
            }
            throw e;
        } catch (RuntimeException e) {
            log.error("일 마감 실패 businessDate={}", businessDate, e);
            throw failed(attempt, new Failure("처리 중 오류", null, null));
        }
        return findRun(attempt.runId());
    }

    private void close(Attempt attempt, Set<Long> noShowReservationIds, long actorId) {
        LocalDate businessDate = attempt.businessDate();
        nightAuditRunRecorder.lock(attempt);
        ClosingReservations closing = precheck(businessDate, noShowReservationIds);

        List<NoShow> noShows = noShowStep.apply(closing, actorId);
        List<PostingError> postingErrors = roomChargeStep.apply(closing, actorId);
        housekeepingStep.apply(closing);
        List<ExpiredOverbooking> expiredOverbookings = nightAuditSupportContract.expireOverbookings(businessDate)
                .stream()
                .map(expired -> new ExpiredOverbooking(expired.caseId(), expired.roomTypeCode(), expired.stayDate(),
                        expired.overCount()))
                .toList();
        proposalExpiryService.expireForNightAudit(businessDate);
        ClosingResult result = new ClosingResult(noShows, postingErrors, expiredOverbookings,
                reconcileStep.check(businessDate), null);
        nightAuditSupportContract.openNextDay(businessDate);
        hotelSettingService.advanceBusinessDate(businessDate, AuditActor.user(actorId));
        nightAuditRunRecorder.complete(attempt, result);
    }

    private void checkNotClosed(LocalDate businessDate) {
        boolean isDone = nightAuditRunRepository.findByBusinessDate(businessDate)
                .filter(run -> run.getStatus() == NightAuditStatus.DONE)
                .isPresent();
        if (isDone || !businessDate.equals(hotelSettingService.get().currentBusinessDate())) {
            throw new CustomException(OperationsErrorCode.NA_ALREADY_DONE);
        }
    }

    private ClosingReservations precheck(LocalDate businessDate, Set<Long> noShowReservationIds) {
        ClosingReservations closing = nightAuditCheckService.findReservations(businessDate);
        Set<Long> arrivalIds = closing.arrivals().stream()
                .map(ReservationView::reservationId)
                .collect(Collectors.toSet());
        List<Cleaning> cleanings = nightAuditCheckService.cleaningsInProgress(businessDate);
        List<MissingRate> missingRates = nightAuditCheckService.missingRatesOf(closing);
        if (!closing.departures().isEmpty() || !cleanings.isEmpty() || !missingRates.isEmpty()
                || !arrivalIds.equals(noShowReservationIds)) {
            throw new CustomException(OperationsErrorCode.NA_PRECHECK_CHANGED,
                    OperationsErrorCode.NA_PRECHECK_CHANGED.getMessage(),
                    new PrecheckChangedDetail(nightAuditCheckService.departuresOf(closing),
                            nightAuditCheckService.arrivalsOf(closing), cleanings, missingRates));
        }
        return closing;
    }

    private CustomException failed(Attempt attempt, Failure failure) {
        nightAuditRunRecorder.fail(attempt, failure);
        return new CustomException(OperationsErrorCode.NA_FAILED, OperationsErrorCode.NA_FAILED.getMessage(),
                Map.of("runId", attempt.runId()));
    }

    private NightAuditRunResponse findRun(long runId) {
        NightAuditRun run = nightAuditRunRepository.findById(runId).orElseThrow();
        return NightAuditRunResponse.of(run,
                appUserRepository.findById(run.getRunBy()).map(AppUser::getName).orElse(null));
    }
}
