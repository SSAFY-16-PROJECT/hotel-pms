package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.exception.AiErrorCode;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.Preference;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Allocation;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Result;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAssignReasons;
import com.ssafy.hotelpms.ai.proposal.roomassign.dto.RoomAssignRunResponse;
import com.ssafy.hotelpms.ai.proposal.roomassign.dto.RoomAssignRunResponse.Unassignable;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.setting.dto.HotelSettingResponse;
import com.ssafy.hotelpms.common.setting.service.HotelSettingService;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RoomAutoAssignService {

    static final Duration LLM_BUDGET = Duration.ofSeconds(25);

    private final HotelSettingService hotelSettingService;
    private final ArrivalCollector arrivalCollector;
    private final PreferenceInterpreter preferenceInterpreter;
    private final RoomOptionReader roomOptionReader;
    private final ReasonWriter reasonWriter;
    private final RoomAssignProposalWriter proposalWriter;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final Clock llmClock;

    public RoomAssignRunResponse propose(long requestedBy) {
        Instant deadline = llmClock.instant().plus(LLM_BUDGET);
        HotelSettingResponse setting = hotelSettingService.get();
        LocalDate businessDate = setting.currentBusinessDate();

        List<ArrivalRequest> arrivals = arrivalCollector.collect(businessDate, setting.checkInTime());
        if (arrivals.isEmpty()) {
            throw new CustomException(AiErrorCode.NO_UNASSIGNED_ARRIVALS);
        }
        UUID batchId = UUID.randomUUID();

        Map<Long, Preference> preferences = preferenceInterpreter.interpret(arrivals, batchId, requestedBy,
                deadline);

        Result result = RoomAllocator.allocate(roomOptionReader.read(businessDate, arrivals, preferences));

        Map<Long, String> reasons = reasonWriter.write(result.allocations(), batchId, requestedBy, deadline);

        Map<Long, String> typeCodes = roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, RoomTypeItem::code));
        int expired = proposalWriter.save(businessDate, batchId, requestedBy, result.allocations(),
                fillMissing(reasons, result.allocations()), typeCodes);

        List<Unassignable> unassignable = result.unassignable().stream()
                .map(arrival -> new Unassignable(arrival.reservationId(), arrival.reservationNo(),
                        Unassignable.NO_ROOM))
                .toList();
        int upgradeCount = (int) result.allocations().stream()
                .filter(allocation -> allocation.room().room().isUpgrade())
                .count();
        boolean isParsed = arrivals.stream()
                .allMatch(arrival -> preferences.getOrDefault(arrival.reservationId(), Preference.failed()).parsed());
        return new RoomAssignRunResponse(batchId, businessDate, result.allocations().size(), upgradeCount, expired,
                unassignable, isParsed);
    }

    private static Map<Long, String> fillMissing(Map<Long, String> reasons, List<Allocation> allocations) {
        Map<Long, String> filled = new HashMap<>(reasons);
        allocations.forEach(allocation -> filled.computeIfAbsent(allocation.arrival().reservationId(),
                id -> RoomAssignReasons.of(allocation)));
        return filled;
    }
}
