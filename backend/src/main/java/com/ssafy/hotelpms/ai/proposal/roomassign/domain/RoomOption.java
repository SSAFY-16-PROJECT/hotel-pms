package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import java.time.OffsetDateTime;
import java.util.List;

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
