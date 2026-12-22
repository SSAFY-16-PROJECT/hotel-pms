package com.ssafy.hotelpms.ai.assistant.tool;

import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import org.springframework.ai.chat.model.ToolContext;

final class ToolSupport {

    static final int MAX_LLM_ROWS = 20;
    static final int MAX_DAYS = 366;
    static final Set<String> ROOM_TYPES = Set.of("STD", "SUP", "DLX", "STE");

    private ToolSupport() {
    }

    static AssistantTurn turn(ToolContext context) {
        return (AssistantTurn) context.getContext().get(AssistantTurn.KEY);
    }

    static LocalDate date(String value) {
        if (value == null || value.isBlank()) {
            throw new ToolInputException("날짜를 주십시오.");
        }
        try {
            return LocalDate.parse(value.strip());
        } catch (DateTimeParseException e) {
            throw new ToolInputException("날짜는 2026-12-21 모양으로 주십시오.");
        }
    }

    static String code(String value, Set<String> allowed, String name) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String code = value.strip().toUpperCase();
        if (!allowed.contains(code)) {
            throw new ToolInputException("%s 값은 %s 중 하나로 주십시오.".formatted(name,
                    String.join(", ", allowed.stream().sorted().toList())));
        }
        return code;
    }

    static DateRange range(String from, String to, int maxDays) {
        LocalDate start = date(from);
        LocalDate end = date(to);
        if (start.isAfter(end)) {
            throw new ToolInputException("시작일이 끝일보다 늦습니다.");
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > maxDays) {
            throw new ToolInputException("기간을 %d일 이내로 줄이십시오.".formatted(maxDays));
        }
        return new DateRange(start, end);
    }

    static <T> List<T> head(List<T> items) {
        return items.size() > MAX_LLM_ROWS ? List.copyOf(items.subList(0, MAX_LLM_ROWS)) : items;
    }

    static <T> Map<String, Integer> countBy(List<T> items, Function<T, String> key) {
        Map<String, Integer> counts = new TreeMap<>();
        items.forEach(item -> counts.merge(key.apply(item), 1, Integer::sum));
        return counts;
    }

    static Map<String, Object> row(Object... keyValues) {
        Map<String, Object> row = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            row.put((String) keyValues[i], keyValues[i + 1]);
        }
        return row;
    }

    record DateRange(LocalDate from, LocalDate to) {
    }
}
