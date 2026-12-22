package com.ssafy.hotelpms.ai.proposal.hkassign.service;

import com.ssafy.hotelpms.ai.exception.AiErrorCode;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.HkAllocator;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.HkAssignReasons;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.HkAssignment;
import com.ssafy.hotelpms.ai.proposal.hkassign.dto.HkAssignRunResponse;
import com.ssafy.hotelpms.ai.proposal.hkassign.service.CleaningCollector.Cleaning;
import com.ssafy.hotelpms.ai.proposal.hkassign.service.HkAssignProposalWriter.Draft;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class HkAutoAssignService {

    private final HotelSettingService hotelSettingService;
    private final CleaningCollector cleaningCollector;
    private final HkAssignProposalWriter proposalWriter;
    private final int minutesPerTask;

    public HkAutoAssignService(HotelSettingService hotelSettingService, CleaningCollector cleaningCollector,
            HkAssignProposalWriter proposalWriter,
            @Value("${pms.housekeeping.minutes-per-task}") int minutesPerTask) {
        this.hotelSettingService = hotelSettingService;
        this.cleaningCollector = cleaningCollector;
        this.proposalWriter = proposalWriter;
        this.minutesPerTask = minutesPerTask;
    }

    public HkAssignRunResponse propose(long requestedBy) {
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
        List<Draft> drafts = assignments.stream()
                .map(assignment -> new Draft(assignment, null, HkAssignReasons.of(assignment)))
                .toList();
        int expired = proposalWriter.save(setting.currentBusinessDate(), batchId, requestedBy, drafts);
        int assigneeCount = (int) assignments.stream().map(HkAssignment::assigneeId).distinct().count();
        boolean isSummarized = assignments.stream().noneMatch(assignment -> assignment.job().hasMemo());
        return new HkAssignRunResponse(batchId, setting.currentBusinessDate(), drafts.size(), assigneeCount, expired,
                isSummarized);
    }
}
