package com.ssafy.hotelpms.ai.proposal.hkassign.service;

import com.ssafy.hotelpms.ai.exception.AiErrorCode;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.HkAllocator;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.HkAssignReasons;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.HkAssignment;
import com.ssafy.hotelpms.ai.proposal.hkassign.dto.HkAssignRunResponse;
import com.ssafy.hotelpms.ai.proposal.hkassign.service.CleaningCollector.Cleaning;
import com.ssafy.hotelpms.ai.proposal.hkassign.service.HkAssignProposalWriter.Draft;
import com.ssafy.hotelpms.ai.proposal.hkassign.service.MemoSummarizer.MemoNote;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class HkAutoAssignService {

    static final Duration LLM_BUDGET = Duration.ofSeconds(25);

    private final HotelSettingService hotelSettingService;
    private final CleaningCollector cleaningCollector;
    private final MemoSummarizer memoSummarizer;
    private final HkAssignProposalWriter proposalWriter;
    private final Clock llmClock;
    private final int minutesPerTask;

    public HkAutoAssignService(HotelSettingService hotelSettingService, CleaningCollector cleaningCollector,
            MemoSummarizer memoSummarizer, HkAssignProposalWriter proposalWriter, Clock llmClock,
            @Value("${pms.housekeeping.minutes-per-task}") int minutesPerTask) {
        this.hotelSettingService = hotelSettingService;
        this.cleaningCollector = cleaningCollector;
        this.memoSummarizer = memoSummarizer;
        this.proposalWriter = proposalWriter;
        this.llmClock = llmClock;
        this.minutesPerTask = minutesPerTask;
    }

    public HkAssignRunResponse propose(long requestedBy) {
        Instant deadline = llmClock.instant().plus(LLM_BUDGET);
        HotelSettingResponse setting = hotelSettingService.get();
        Cleaning cleaning = cleaningCollector.collect(setting);
        if (cleaning.jobs().isEmpty()) {
            throw new CustomException(AiErrorCode.NO_UNASSIGNED_HK_TASKS);
        }
        if (cleaning.staff().isEmpty()) {
            throw new CustomException(AiErrorCode.NO_ACTIVE_HOUSEKEEPER);
        }
        List<HkAssignment> assignments = HkAllocator.allocate(cleaning.jobs(), cleaning.staff(), StayTimes.now(),
                minutesPerTask);
        UUID batchId = UUID.randomUUID();
        Map<Long, MemoNote> notes = memoSummarizer.summarize(assignments, batchId, requestedBy, deadline);
        List<Draft> drafts = assignments.stream()
                .map(assignment -> draftOf(assignment, notes.get(assignment.job().taskId())))
                .toList();
        int expired = proposalWriter.save(setting.currentBusinessDate(), batchId, requestedBy, drafts);
        int assigneeCount = (int) assignments.stream().map(HkAssignment::assigneeId).distinct().count();
        boolean isSummarized = assignments.stream()
                .map(HkAssignment::job)
                .allMatch(job -> !job.hasMemo() || notes.containsKey(job.taskId()));
        return new HkAssignRunResponse(batchId, setting.currentBusinessDate(), drafts.size(), assigneeCount, expired,
                isSummarized);
    }

    private static Draft draftOf(HkAssignment assignment, MemoNote note) {
        String reason = note == null || note.reason() == null ? HkAssignReasons.of(assignment) : note.reason();
        return new Draft(assignment, note == null ? null : note.summary(), reason);
    }
}
