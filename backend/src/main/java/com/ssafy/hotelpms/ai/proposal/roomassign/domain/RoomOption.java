package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import java.time.OffsetDateTime;
import java.util.List;

// ③ 후보 한 칸: 코드가 고른 배정 가능한 호실(같은 타입, 기간 겹침 없음, 고장 아님, 사용 중. BR-13)
// upgradeTypeId가 있으면 상위 타입 후보이고, rankGap은 예약 타입과 순위 차이
public record RoomOption(
        long roomId,
        String roomNo,
        int floor,
        String roomTypeCode,
        List<String> features,
        boolean ready,
        OffsetDateTime expectedDoneAt,
        Long upgradeTypeId,
        int rankGap) {

    public RoomOption {
        features = List.copyOf(features);
    }

    public boolean isUpgrade() {
        return upgradeTypeId != null;
    }
}
