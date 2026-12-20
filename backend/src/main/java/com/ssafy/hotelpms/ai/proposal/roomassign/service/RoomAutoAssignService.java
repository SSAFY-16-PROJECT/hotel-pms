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

// AP-01 객실 배정 제안 만들기(AI-1, UC-21). 관리자 버튼으로만 실행(D-14)
// LLM을 부르는 ②⑥은 DB 트랜잭션 밖, 저장 ⑦만 한 트랜잭션
@Service
@RequiredArgsConstructor
public class RoomAutoAssignService {

    // 동기 응답 전체 30초 안(AP-01). 남는 5초는 모으기·배분·저장 몫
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

        // ① 모으기
        List<ArrivalRequest> arrivals = arrivalCollector.collect(businessDate, setting.checkInTime());
        if (arrivals.isEmpty()) {
            throw new CustomException(AiErrorCode.NO_UNASSIGNED_ARRIVALS);
        }
        UUID batchId = UUID.randomUUID();

        // ② 해석. 빠진 예약은 해석 실패로 봄
        Map<Long, Preference> preferences = preferenceInterpreter.interpret(arrivals, batchId, requestedBy,
                deadline);

        // ③ 후보 ④ 점수 ⑤ 배분
        Result result = RoomAllocator.allocate(roomOptionReader.read(arrivals, preferences));

        // ⑥ 이유. 빠진 예약은 정형 문장
        Map<Long, String> reasons = reasonWriter.write(result.allocations(), batchId, requestedBy, deadline);

        // ⑦ 저장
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
