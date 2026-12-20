package com.ssafy.hotelpms.ai.llm.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(AiProperties.class)
public class LlmConfig {

    // 하루 호출 상한은 영업일이 아니라 서울 날짜(자정) 기준(FR-AI-08). 테스트에서 시각을 바꿀 수 있게 빈으로 둠
    public static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Bean
    public Clock llmClock() {
        return Clock.system(SEOUL);
    }
}
