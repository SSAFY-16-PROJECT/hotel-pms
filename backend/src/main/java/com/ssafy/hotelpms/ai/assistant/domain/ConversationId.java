package com.ssafy.hotelpms.ai.assistant.domain;

import java.time.LocalDate;

public final class ConversationId {

    private ConversationId() {
    }

    public static String of(long userId, LocalDate businessDate) {
        return userPrefix(userId) + businessDate;
    }

    public static String userPrefix(long userId) {
        return userId + ":";
    }
}
