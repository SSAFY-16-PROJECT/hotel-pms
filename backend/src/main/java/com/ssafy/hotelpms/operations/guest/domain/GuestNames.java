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

    // 한 칸으로 받은 이름: 한글이 있으면 한글 이름, 없으면 영문 이름(OP-08 실제 투숙객)
    public static boolean isKorean(String name) {
        return name != null && name.codePoints()
                .anyMatch(codePoint -> Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HANGUL);
    }

    // 이름 확인: 영문은 대문자·공백 하나, 한글은 공백 제거. 둘 중 하나라도 같으면 같은 이름(FR-B2-05)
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
