package com.ssafy.hotelpms.ai.assistant.dto;

import java.util.List;
import java.util.Map;

public record AnswerTable(List<Column> columns, List<Map<String, Object>> rows, int totalCount, int moreCount) {

    public static final int MAX_ROWS = 20;

    public static AnswerTable of(List<Column> columns, List<Map<String, Object>> rows) {
        List<Map<String, Object>> shown = rows.size() > MAX_ROWS ? rows.subList(0, MAX_ROWS) : rows;
        return new AnswerTable(columns, List.copyOf(shown), rows.size(), Math.max(0, rows.size() - MAX_ROWS));
    }

    public record Column(String key, String label, LinkType linkType) {

        public static Column of(String key, String label) {
            return new Column(key, label, null);
        }
    }

    public enum LinkType {
        RESERVATION,
        ROOM
    }
}
