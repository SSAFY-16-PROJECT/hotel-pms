package com.ssafy.hotelpms.ai.llm.prompt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PromptsTest {

    private final Prompts prompts = new Prompts();

    @Test
    @DisplayName("지시문 파일을 읽고 줄바꿈은 LF로 맞춘다")
    void readsFiles() {
        assertThat(prompts.roomPreference()).startsWith("너는 호텔 객실 배정을 돕는다.").contains("HIGH_FLOOR")
                .doesNotContain("\r");
        assertThat(prompts.roomReason()).startsWith("너는 호텔 프런트 관리자에게").doesNotContain("\r");
        assertThat(prompts.hkMemo()).startsWith("너는 호텔 청소 관리자에게").doesNotContain("\r");
    }

    @Test
    @DisplayName("비서 지시문의 자리표시자가 남으면 보내지 않고 예외")
    void assistantNeedsAllValues() {
        assertThatThrownBy(() -> prompts.assistant(Map.of("today", "2026-12-04(금)")))
                .isInstanceOf(IllegalStateException.class);
    }
}
