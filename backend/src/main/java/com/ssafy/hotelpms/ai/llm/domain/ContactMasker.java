package com.ssafy.hotelpms.ai.llm.domain;

import java.util.regex.Pattern;

// 자유 텍스트의 전화번호·이메일 모양을 [연락처]로(BR-12). LLM 입력, 호출 기록, 제안 payload에 같은 값을 씀
public final class ContactMasker {

    public static final String MASK = "[연락처]";

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    // 국가번호(+82) 선택, 지역·휴대폰 번호 2~4자리, 가운데 3~4자리, 끝 4자리. 날짜(2026-12-19)는 끝이 2자리라 걸리지 않음
    private static final Pattern PHONE = Pattern.compile(
            "(?<!\\d)(?:\\+\\d{1,3}[-.\\s]?)?\\(?0?\\d{1,3}\\)?[-.\\s]?\\d{3,4}[-.\\s]?\\d{4}(?!\\d)");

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
