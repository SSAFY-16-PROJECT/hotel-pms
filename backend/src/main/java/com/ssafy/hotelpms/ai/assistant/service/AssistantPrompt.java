package com.ssafy.hotelpms.ai.assistant.service;

import com.ssafy.hotelpms.ai.llm.prompt.Prompts;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AssistantPrompt {

    private final Prompts prompts;

    public String system(LocalDate today) {
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate sunday = monday.plusDays(6);
        LocalDate firstOfMonth = today.withDayOfMonth(1);
        LocalDate firstOfNextMonth = firstOfMonth.plusMonths(1);
        Map<String, Object> values = new HashMap<>();
        values.put("today", day(today));
        values.put("yesterday", day(today.minusDays(1)));
        values.put("tomorrow", day(today.plusDays(1)));
        values.put("dayAfterTomorrow", day(today.plusDays(2)));
        values.put("weekStart", monday);
        values.put("weekEnd", sunday);
        values.put("weekendStart", sunday.minusDays(1));
        values.put("weekendEnd", sunday);
        values.put("lastWeekStart", monday.minusWeeks(1));
        values.put("lastWeekEnd", sunday.minusWeeks(1));
        values.put("nextWeekStart", monday.plusWeeks(1));
        values.put("nextWeekEnd", sunday.plusWeeks(1));
        values.put("monthStart", firstOfMonth);
        values.put("monthEnd", firstOfNextMonth.minusDays(1));
        values.put("nextMonthStart", firstOfNextMonth);
        values.put("nextMonthEnd", firstOfNextMonth.plusMonths(1).minusDays(1));
        return prompts.assistant(values);
    }

    private static String day(LocalDate date) {
        return date + "(" + date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.KOREAN) + ")";
    }
}
