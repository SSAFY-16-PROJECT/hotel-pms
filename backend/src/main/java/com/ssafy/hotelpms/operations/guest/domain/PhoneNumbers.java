package com.ssafy.hotelpms.operations.guest.domain;

// 게스트 전화번호 정규화는 여기 한 곳에서만 한다(BR-20)
public final class PhoneNumbers {

    private static final String KOREA_PREFIX = "+82";

    private PhoneNumbers() {
    }

    // 숫자가 없으면 null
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
