package com.ssafy.hotelpms.operations.guest.domain;

// 이름·이메일은 부분 일치, 숫자 4자리 이상이면 전화번호도 찾는다(OP-21)
public record GuestSearch(String textPattern, String phonePattern) {

    private static final int MIN_PHONE_DIGITS = 4;
    private static final String NO_MATCH = "";

    public static GuestSearch of(String q) {
        String text = q == null ? "" : q.strip();
        return new GuestSearch("%" + escape(text) + "%", phonePattern(text));
    }

    // 정규화 번호는 +82 뒤에 0이 없으므로 앞의 0을 뺀다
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
