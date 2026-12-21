package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import com.ssafy.hotelpms.operations.room.domain.RoomFeature;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public record Preference(List<String> tags, boolean parsed) {

    private static final List<List<String>> OPPOSITES = List.of(
            List.of(RoomFeature.HIGH_FLOOR.name(), RoomFeature.LOW_FLOOR.name()),
            List.of(RoomFeature.NEAR_ELEVATOR.name(), RoomFeature.FAR_ELEVATOR.name()));

    public Preference {
        tags = List.copyOf(tags);
    }

    public static Preference none() {
        return new Preference(List.of(), true);
    }

    public static Preference failed() {
        return new Preference(List.of(), false);
    }

    // 모르는 태그는 버리고, 서로 반대인 태그가 함께 오면 둘 다 버림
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
