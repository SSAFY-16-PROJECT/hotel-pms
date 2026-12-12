package com.ssafy.hotelpms.common.privacy;

public final class PersonalInfoMasker {

    private static final String KOREA_CODE = "82";
    private static final int PHONE_HEAD = 3;
    private static final int PHONE_TAIL = 4;
    private static final int EMAIL_VISIBLE = 2;

    private PersonalInfoMasker() {
    }

    public static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return phone;
        }
        String digits = phone.replaceAll("\\D", "");
        if (phone.strip().startsWith("+" + KOREA_CODE)) {
            digits = "0" + digits.substring(KOREA_CODE.length());
        }
        if (digits.length() <= PHONE_HEAD + PHONE_TAIL) {
            return "*".repeat(digits.length());
        }
        return digits.substring(0, PHONE_HEAD) + "-****-" + digits.substring(digits.length() - PHONE_TAIL);
    }

    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return email;
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        int visible = Math.min(EMAIL_VISIBLE, at);
        return email.substring(0, visible) + "***" + email.substring(at);
    }
}
