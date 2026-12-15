package com.ssafy.hotelpms.operations.guest.domain;

import java.util.Locale;

public final class GuestNames {

    private GuestNames() {
    }

    public static String normalizeKo(String nameKo) {
        return blankToNull(nameKo);
    }

    // 영문 이름은 대문자·공백 하나로 저장(OP-23)
    public static String normalizeEn(String nameEn) {
        String value = blankToNull(nameEn);
        return value == null ? null : value.replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
    }

    public static String displayName(String nameKo, String nameEn) {
        return nameKo != null ? nameKo : nameEn;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
