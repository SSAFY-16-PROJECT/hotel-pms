package com.ssafy.hotelpms.operations.guest.domain;

// 전화번호 정규화 단일 지점(BR-20)
public final class PhoneNumbers {

    private static final String KOREA_PREFIX = "+82";

    private PhoneNumbers() {
    }

    // 숫자 없는 입력: null
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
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
