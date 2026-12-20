package com.ssafy.hotelpms.ai.proposal.roomassign.domain;

import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Allocation;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

// ⑥ 이유 한 줄의 정형 문장(FR-AI1-06). LLM 이유가 실패하면 이 문장을 씀(AP-01 ④, FR-AI-06)
// LLM 이유(LlmReasonWriter)에도 이 문장을 초안으로 넘김
// 예: "고층·엘리베이터 원거리 요청 → 9층 908호, 청소 완료"
public final class RoomAssignReasons {

    public static final String PARSE_FAILED = "선호 해석 실패, 조건만 반영";

    // 화면 태그 이름(FR-B1-02)과 같음
    private static final Map<String, String> LABELS = Map.of(
            "HIGH_FLOOR", "고층",
            "LOW_FLOOR", "저층",
            "NEAR_ELEVATOR", "엘리베이터 근처",
            "FAR_ELEVATOR", "엘리베이터 원거리",
            "CORNER", "코너",
            "AWAY_FROM_ROAD", "도로 반대편",
            "CITY_VIEW", "시티뷰",
            "BATHTUB", "욕조");

    private RoomAssignReasons() {
    }

    public static String of(Allocation allocation) {
        return withParseNote(allocation, sentence(allocation));
    }

    // 해석에 실패했으면 앞에 "선호 해석 실패, 조건만 반영"(UC-21 3e). LLM 이유 문장에도 코드가 붙임
    public static String withParseNote(Allocation allocation, String sentence) {
        return allocation.preference().parsed() ? sentence : PARSE_FAILED + ". " + sentence;
    }

    // 표시 이름이 붙은 사실들(LLM에 넘기는 값과 같음)
    public static String target(RoomOption room) {
        return room.isUpgrade()
                ? room.roomTypeCode() + " 무상 업그레이드 " + room.floor() + "층 " + room.roomNo() + "호"
                : room.floor() + "층 " + room.roomNo() + "호";
    }

    public static String readiness(RoomScore chosen) {
        return switch (chosen.readiness()) {
            case READY -> "청소 완료";
            case DONE_BY_ARRIVAL -> "도착 전 청소 완료 예정";
            case UNKNOWN -> "청소 확인 필요";
        };
    }

    // 정형 문장(앞말 없이)
    public static String sentence(Allocation allocation) {
        RoomScore chosen = allocation.room();
        RoomOption room = chosen.room();
        Preference preference = allocation.preference();

        String cause;
        if (room.isUpgrade()) {
            cause = "같은 타입 빈 방 없음";
        } else if (!chosen.matched().isEmpty()) {
            cause = labels(chosen.matched()) + " 요청";
        } else if (!preference.tags().isEmpty()) {
            cause = labels(preference.tags()) + " 요청, 맞는 빈 방 없음";
        } else {
            cause = "선호 없음";
        }

        List<String> notes = new ArrayList<>();
        notes.add(readiness(chosen));
        if (allocation.arrival().revisit()) {
            notes.add("재방문 우대");
        }
        return cause + " → " + target(room) + ", " + String.join(", ", notes);
    }

    public static String labels(List<String> tags) {
        return tags.stream().map(tag -> LABELS.getOrDefault(tag, tag)).collect(Collectors.joining("·"));
    }
}
