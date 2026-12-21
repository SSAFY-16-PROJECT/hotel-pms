package com.ssafy.hotelpms.ai.llm.service;

import com.ssafy.hotelpms.ai.llm.config.AiProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class LlmResponseCache {

    private static final int MAX_ENTRIES = 500;

    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private final AiProperties properties;
    private final Clock llmClock;

    LlmResponseCache(AiProperties properties, Clock llmClock) {
        this.properties = properties;
        this.llmClock = llmClock;
    }

    public Optional<String> get(String key) {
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

    public void put(String key, String output) {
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
