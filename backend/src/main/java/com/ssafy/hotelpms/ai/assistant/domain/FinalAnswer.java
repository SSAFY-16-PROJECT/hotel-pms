package com.ssafy.hotelpms.ai.assistant.domain;

public record FinalAnswer(ReplyType type, String summary, String tableFrom, Screen screen) {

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
