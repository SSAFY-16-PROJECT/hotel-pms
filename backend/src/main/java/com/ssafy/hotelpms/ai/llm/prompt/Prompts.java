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
    private final String assistant = read("assistant");

    public String roomPreference() {
        return roomPreference;
    }

    public String roomReason() {
        return roomReason;
    }

    // PromptTemplate(StringTemplate)은 줄바꿈을 OS 값으로 바꿔서 쓰지 않음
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
            // git이 Windows에서 CRLF로 꺼내도 OS와 상관없이 같은 지시문을 보냄
            return new ClassPathResource("prompts/" + name + ".txt").getContentAsString(StandardCharsets.UTF_8)
                    .replace("\r\n", "\n");
        } catch (IOException e) {
            throw new UncheckedIOException("지시문 파일을 읽지 못함: " + name, e);
        }
    }
}
