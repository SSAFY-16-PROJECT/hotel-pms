package com.ssafy.hotelpms.ai.assistant.domain;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

// 칸 설명은 지시문 대신 답 형식 스키마로 모델에 감
public record FinalAnswer(
        @JsonPropertyDescription("ANSWER 도구 결과로 답함, CLARIFY 필요한 값을 되물음, UNSUPPORTED 할 수 없는 일")
        ReplyType type,
        @JsonPropertyDescription("합니다체 한두 문장. 답에 쓴 조건(기간·타입·출처·상태)을 함께 밝힘")
        String summary,
        @JsonPropertyDescription("화면 표로 보일 결과를 낸 도구 이름. 표가 필요 없으면 빈 문자열")
        String tableFrom,
        @JsonPropertyDescription("함께 보일 바로 가기 화면. 없으면 NONE")
        Screen screen) {

    public enum ReplyType {
        ANSWER,
        CLARIFY,
        UNSUPPORTED
    }

    public enum Screen {
        NONE(null, null),
        RESERVATIONS("예약 목록에서 보기", "/reservations"),
        FRONT("프론트에서 보기", "/front"),
        ROOM_STATUS("객실 상태에서 보기", "/rooms/status"),
        INVENTORY("요금·재고에서 보기", "/inventory"),
        PROPOSALS("승인함에서 보기", "/proposals");

        private final String label;
        private final String path;

        Screen(String label, String path) {
            this.label = label;
            this.path = path;
        }

        public String label() {
            return label;
        }

        public String path() {
            return path;
        }
    }
}
