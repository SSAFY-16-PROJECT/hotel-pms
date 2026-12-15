package com.ssafy.hotelpms.operations.guest.domain;

// 게스트 검색 조건(OP-21)
public record GuestSearch(String textPattern, String phonePattern) {

    private static final int MIN_PHONE_DIGITS = 4;
    private static final String NO_MATCH = "";

    public static GuestSearch of(String q) {
        String text = q == null ? "" : q.strip();
        return new GuestSearch("%" + escape(text) + "%", phonePattern(text));
    }

    // 앞자리 0 제거: 정규화 번호(+82…)에는 0이 없음
    private static String phonePattern(String text) {
        String digits = text.replaceAll("\\D", "");
        if (digits.length() < MIN_PHONE_DIGITS) {
            return NO_MATCH;
        }
        if (digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        return "%" + digits + "%";
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
