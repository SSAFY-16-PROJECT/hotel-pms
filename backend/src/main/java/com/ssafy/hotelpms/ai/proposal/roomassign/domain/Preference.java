package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import com.ssafy.hotelpms.operations.room.domain.RoomFeature;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// ② 해석 결과: 선호 태그(호실 특징 8종, D-07)와 해석 성공 여부
public record Preference(List<String> tags, boolean parsed) {

    private static final List<List<String>> OPPOSITES = List.of(
            List.of(RoomFeature.HIGH_FLOOR.name(), RoomFeature.LOW_FLOOR.name()),
            List.of(RoomFeature.NEAR_ELEVATOR.name(), RoomFeature.FAR_ELEVATOR.name()));

    public Preference {
        tags = List.copyOf(tags);
    }

    // 요청 글이 없으면 해석할 것이 없으니 성공으로 봄
    public static Preference none() {
        return new Preference(List.of(), true);
    }

    // 해석 실패·상한 초과: 선호 없음으로 진행(UC-21 3e)
    public static Preference failed() {
        return new Preference(List.of(), false);
    }

    // 모르는 태그는 버리고, 서로 반대인 태그가 함께 오면 둘 다 버림(코드가 규칙을 지킴, BR-13)
    public static Preference parsed(Collection<String> rawTags) {
        Set<String> tags = new LinkedHashSet<>();
        rawTags.stream().filter(RoomFeature::isKnown).forEach(tags::add);
        for (List<String> pair : OPPOSITES) {
            if (tags.containsAll(pair)) {
                tags.removeAll(pair);
            }
        }
        return new Preference(new ArrayList<>(tags), true);
    }

    public List<String> matchedBy(Collection<String> roomFeatures) {
        return tags.stream().filter(roomFeatures::contains).toList();
    }
}
