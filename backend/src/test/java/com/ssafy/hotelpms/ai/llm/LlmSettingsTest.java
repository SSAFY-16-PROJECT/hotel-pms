package com.ssafy.hotelpms.ai.llm;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.TestcontainersConfiguration;
import com.ssafy.hotelpms.ai.llm.config.AiProperties;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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

    @Test
    @DisplayName("pms.ai 설정을 읽고, 기본 모델은 해석·비서 모두 gpt-5.6-sol, 추론 강도 none, 비서 30초, 비서 제안 기한 2시간")
    void bindsAiProperties() {
        assertThat(properties.dailyCallLimit()).isEqualTo(300);
        assertThat(properties.maxTokensPerRequest()).isEqualTo(4000);
        assertThat(properties.maxToolCallsPerQuestion()).isEqualTo(5);
        assertThat(properties.cacheTtl()).isEqualTo(Duration.ofMinutes(5));
        assertThat(properties.lightTimeout()).isEqualTo(Duration.ofSeconds(12));
        assertThat(properties.models().light()).isEqualTo("gpt-5.6-sol");
        assertThat(properties.models().assistant()).isEqualTo("gpt-5.6-sol");
        assertThat(properties.reasoningEffort()).isEqualTo("none");
        assertThat(properties.assistantTimeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(properties.proposalTtl()).isEqualTo(Duration.ofHours(2));
    }

    @Test
    @DisplayName("테스트에서는 키를 비우고 SDK 재시도를 끈다")
    void testsNeverReachGms() {
        assertThat(environment.getProperty("spring.ai.openai.api-key")).isEqualTo("not-set");
        assertThat(environment.getProperty("spring.ai.openai.max-retries")).isEqualTo("0");
        assertThat(environment.getProperty("spring.ai.openai.chat.options.model")).isEqualTo("gpt-5.6-sol");
    }
}
