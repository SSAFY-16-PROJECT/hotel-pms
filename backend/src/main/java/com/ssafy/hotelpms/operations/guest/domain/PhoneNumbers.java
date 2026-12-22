package com.ssafy.hotelpms.operations.guest.domain;

// 전화번호 정규화 단일 지점(BR-20)
public final class PhoneNumbers {

    private static final String KOREA_PREFIX = "+82";
    private static final String MASK = "*";
    private static final int MIN_LENGTH = 10;

    private PhoneNumbers() {
    }

    public static String normalize(String raw) {
        if (raw == null || raw.contains(MASK)) {
            return null;
        }
        String phone = withCountryCode(raw);
        return phone == null || phone.length() < MIN_LENGTH ? null : phone;
    }

    private static String withCountryCode(String raw) {
        String digits = raw.replaceAll("\\D", "");
        if (digits.isEmpty()) {
            return null;
        }
        if (raw.strip().startsWith("+")) {
            return "+" + digits;
        }
        if (digits.startsWith("0")) {
            return KOREA_PREFIX + digits.substring(1);
        }
        return "+" + digits;
    }
}
