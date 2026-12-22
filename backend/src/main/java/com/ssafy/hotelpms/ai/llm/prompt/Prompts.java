package com.ssafy.hotelpms.ai.llm.prompt;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public class Prompts {

    private final String roomPreference = read("room-preference");
    private final String roomReason = read("room-reason");
    private final String hkMemo = read("hk-memo");
    private final String assistant = read("assistant");

    public String roomPreference() {
        return roomPreference;
    }

    public String roomReason() {
        return roomReason;
    }

    public String hkMemo() {
        return hkMemo;
    }

    public String assistant(Map<String, Object> values) {
        String text = assistant;
        for (Map.Entry<String, Object> value : values.entrySet()) {
            text = text.replace("{" + value.getKey() + "}", String.valueOf(value.getValue()));
        }
        if (text.contains("{")) {
            throw new IllegalStateException("지시문 자리표시자가 남음: assistant");
        }
        return text;
    }

    private static String read(String name) {
        try {
            return new ClassPathResource("prompts/" + name + ".txt").getContentAsString(StandardCharsets.UTF_8)
                    .replace("\r\n", "\n");
        } catch (IOException e) {
            throw new UncheckedIOException("지시문 파일을 읽지 못함: " + name, e);
        }
    }
}
