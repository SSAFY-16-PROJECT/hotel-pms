package com.ssafy.hotelpms.operations.guest.domain;

import java.util.Locale;

public final class GuestNames {

    private GuestNames() {
    }

    public static String normalizeKo(String nameKo) {
        return blankToNull(nameKo);
    }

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
