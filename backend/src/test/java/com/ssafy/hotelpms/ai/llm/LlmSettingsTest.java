package com.ssafy.hotelpms.ai.llm;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.ai.llm.config.AiProperties;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.responses.OpenAiResponsesChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class LlmSettingsTest {

    @Autowired
    AiProperties properties;

    @Autowired
    Environment environment;

    @Autowired
    ChatModel chatModel;

    @Test
    @DisplayName("pms.ai 설정을 읽고, 해석은 gpt-6.1-sol·low, 비서는 gpt-6-luna·none에 예비 gpt-6.1-sol, 비서 30초, 비서 제안 기한 2시간")
    void bindsAiProperties() {
        assertThat(properties.dailyCallLimit()).isEqualTo(300);
        assertThat(properties.maxTokensPerRequest()).isEqualTo(4000);
        assertThat(properties.maxToolCallsPerQuestion()).isEqualTo(5);
        assertThat(properties.cacheTtl()).isEqualTo(Duration.ofMinutes(5));
        assertThat(properties.lightTimeout()).isEqualTo(Duration.ofSeconds(12));
        assertThat(properties.models().light()).isEqualTo("gpt-6.1-sol");
        assertThat(properties.models().assistant()).isEqualTo("gpt-6-luna");
        assertThat(properties.models().assistantFallback()).isEqualTo("gpt-6.1-sol");
        assertThat(properties.reasoningEffort()).isEqualTo("low");
        assertThat(properties.assistantReasoningEffort()).isEqualTo("none");
        assertThat(properties.assistantTimeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(properties.proposalTtl()).isEqualTo(Duration.ofHours(2));
    }

    @Test
    @DisplayName("테스트에서는 키를 비우고 SDK 재시도를 끈다. 호출은 Responses API 모델로 한다")
    void testsNeverReachGms() {
        assertThat(environment.getProperty("spring.ai.openai.api-key")).isEqualTo("not-set");
        assertThat(environment.getProperty("spring.ai.openai.max-retries")).isEqualTo("0");
        assertThat(environment.getProperty("spring.ai.openai.responses.model")).isEqualTo("gpt-6.1-sol");
        assertThat(chatModel).isInstanceOf(OpenAiResponsesChatModel.class);
    }
}
