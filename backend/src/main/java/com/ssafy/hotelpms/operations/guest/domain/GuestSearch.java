package com.ssafy.hotelpms.operations.guest.domain;

public record GuestSearch(String textPattern, String phonePattern) {

    private static final int MIN_PHONE_DIGITS = 4;
    private static final String NO_MATCH = "";

    public static GuestSearch of(String q) {
        String text = q == null ? "" : q.strip();
        return new GuestSearch("%" + escape(text) + "%", phonePattern(text));
    }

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
