package com.ssafy.hotelpms.ai.assistant.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.hotelpms.ai.llm.prompt.Prompts;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AssistantPromptTest {

    private final AssistantPrompt prompt = new AssistantPrompt(new Prompts());

    @Test
    @DisplayName("연말 영업일: 주·달이 해를 넘어가도 날짜를 그대로 풀어 준다")
    void yearEnd() {
        String system = prompt.system(LocalDate.parse("2026-12-31"));

        assertThat(system)
                .contains("오늘: 2026-12-31(목), 어제: 2026-12-30(수), 내일: 2027-01-01(금)")
                .contains("이번 주: 2026-12-28 ~ 2027-01-03, 이번 주말: 2027-01-02 ~ 2027-01-03")
                .contains("지난주: 2026-12-21 ~ 2026-12-27, 다음 주: 2027-01-04 ~ 2027-01-10")
                .contains("이번 달: 2026-12-01 ~ 2026-12-31, 다음 달: 2027-01-01 ~ 2027-01-31");
    }

    @Test
    @DisplayName("일요일 영업일은 그 주 월요일부터 센다. 2월은 말일이 28일")
    void sundayAndFebruary() {
        String system = prompt.system(LocalDate.parse("2027-01-31"));

        assertThat(system)
                .contains("오늘: 2027-01-31(일)")
                .contains("이번 주: 2027-01-25 ~ 2027-01-31, 이번 주말: 2027-01-30 ~ 2027-01-31")
                .contains("다음 달: 2027-02-01 ~ 2027-02-28")
                .doesNotContain("{", "}");
    }
}
