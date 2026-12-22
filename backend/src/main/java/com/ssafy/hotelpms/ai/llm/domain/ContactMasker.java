package com.ssafy.hotelpms.ai.llm.domain;

import java.util.regex.Pattern;

public final class ContactMasker {

    public static final String MASK = "[연락처]";

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    private static final Pattern PHONE = Pattern.compile(
            "(?<![\\dA-Za-z])(?:\\+\\d{1,3}[-.\\s]?)?\\(?0?\\d{1,3}\\)?[-.\\s]?\\d{3,4}[-.\\s]?\\d{4}(?!\\d)");

    private ContactMasker() {
    }

    public static String mask(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        String masked = EMAIL.matcher(text).replaceAll(MASK);
        return PHONE.matcher(masked).replaceAll(MASK);
    }
}
