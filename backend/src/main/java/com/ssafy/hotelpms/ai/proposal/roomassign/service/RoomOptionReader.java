package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.Preference;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Request;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomOption;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomScorer;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse.CandidateRoom;
import com.ssafy.hotelpms.operations.assignment.dto.RoomCandidatesResponse.UpperTypeGroup;
import com.ssafy.hotelpms.operations.assignment.service.RoomCandidateService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

// ③ 후보 + ④ 점수: 수동 배정 화면(OP-06)과 같은 후보 계산을 써서 규칙을 한 곳에 둠(BR-13)
// 같은 타입, 기간 겹침 없음, 고장 아님, 사용 중. 상위 타입은 순위가 크고 최대 인원 이상이며 기간 중 남은 수가 있는 타입
@Slf4j
@Component
@RequiredArgsConstructor
class RoomOptionReader {

    private final RoomCandidateService roomCandidateService;
    private final RoomTypeQueryContract roomTypeQueryContract;

    List<Request> read(List<ArrivalRequest> arrivals, Map<Long, Preference> preferences) {
        Map<Long, RoomTypeItem> types = roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, Function.identity()));
        return arrivals.stream()
                .map(arrival -> request(arrival, preferences.getOrDefault(arrival.reservationId(),
                        Preference.failed()), types))
                .toList();
    }

    private Request request(ArrivalRequest arrival, Preference preference, Map<Long, RoomTypeItem> types) {
        RoomCandidatesResponse candidates;
        try {
            candidates = roomCandidateService.findCandidates(arrival.reservationId());
        } catch (CustomException e) {
            // 그사이 상태가 바뀐 예약: 후보 없음으로 두어 배정 불가로 알림
            log.info("자동 배정 후보를 읽지 못함: reservationId={}, code={}", arrival.reservationId(),
                    e.getErrorCode().getCode());
            return new Request(arrival, preference, List.of(), List.of(), Map.of());
        }

        String sameTypeCode = candidates.sameType().roomTypeCode();
        List<RoomOption> sameType = candidates.sameType().rooms().stream()
                .map(room -> option(room, sameTypeCode, null, 0))
                .toList();

        RoomTypeItem baseType = types.get(candidates.sameType().roomTypeId());
        List<RoomOption> upgrades = candidates.upperTypes().stream()
                .flatMap(group -> group.rooms().stream().map(room -> option(room, group.roomTypeCode(),
                        group.roomTypeId(), rankGap(types, baseType, group))))
                .toList();
        // 이미 그 타입이면 재고를 차지하고 있어 남은 수와 상관없음(OP-06과 같음)
        Map<Long, Integer> remaining = new HashMap<>();
        candidates.upperTypes().forEach(group -> remaining.put(group.roomTypeId(),
                group.roomTypeId() == arrival.roomTypeId() ? Integer.MAX_VALUE : group.remaining()));

        return new Request(arrival, preference,
                sameType.stream().map(room -> RoomScorer.score(arrival, preference, room)).toList(),
                upgrades.stream().map(room -> RoomScorer.score(arrival, preference, room)).toList(),
                remaining);
    }

    private static RoomOption option(CandidateRoom room, String typeCode, Long upgradeTypeId, int rankGap) {
        return new RoomOption(room.roomId(), room.roomNo(), room.floor(), typeCode, room.features(), room.ready(),
                room.housekeeping() == null ? null : room.housekeeping().expectedDoneAt(), upgradeTypeId, rankGap);
    }

    private static int rankGap(Map<Long, RoomTypeItem> types, RoomTypeItem baseType, UpperTypeGroup group) {
        RoomTypeItem upper = types.get(group.roomTypeId());
        return baseType == null || upper == null ? 1 : Math.max(upper.rank() - baseType.rank(), 1);
    }
}
