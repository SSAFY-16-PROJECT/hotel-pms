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

    public static boolean isKorean(String name) {
        return name != null && name.codePoints()
                .anyMatch(codePoint -> Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HANGUL);
    }

    public static boolean isSameName(String bookedName, String nameKo, String nameEn) {
        if (bookedName == null || bookedName.isBlank()) {
            return true;
        }
        String booked = bookedName.strip();
        boolean isSameKo = nameKo != null && booked.replaceAll("\\s+", "").equals(nameKo.replaceAll("\\s+", ""));
        boolean isSameEn = nameEn != null && normalizeEn(booked).equals(normalizeEn(nameEn));
        return isSameKo || isSameEn;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
