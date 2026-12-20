package com.ssafy.hotelpms.ai.llm.service;

import com.ssafy.hotelpms.ai.llm.config.AiProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

// 같은 입력 캐시: 서버 메모리, pms.ai.cache-ttl(5분). 키는 연락처를 가린 뒤의 입력(FR-AI-08, D-37)
// 형식 검사를 통과한 응답 글만 넣음
@Component
class LlmResponseCache {

    // 메모리를 묶어 두지 않게 넘으면 지난 것부터 비움
    private static final int MAX_ENTRIES = 500;

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private final AiProperties properties;
    private final Clock llmClock;

    LlmResponseCache(AiProperties properties, Clock llmClock) {
        this.properties = properties;
        this.llmClock = llmClock;
    }

    Optional<String> get(String key) {
        Entry entry = entries.get(key);
        if (entry == null) {
            return Optional.empty();
        }
        if (entry.expiresAt().isAfter(llmClock.instant())) {
            return Optional.of(entry.output());
        }
        entries.remove(key, entry);
        return Optional.empty();
    }

    void put(String key, String output) {
        Instant now = llmClock.instant();
        if (entries.size() >= MAX_ENTRIES) {
            entries.values().removeIf(entry -> !entry.expiresAt().isAfter(now));
        }
        if (entries.size() >= MAX_ENTRIES) {
            entries.clear();
        }
        entries.put(key, new Entry(output, now.plus(properties.cacheTtl())));
    }

    private record Entry(String output, Instant expiresAt) {
    }
}
