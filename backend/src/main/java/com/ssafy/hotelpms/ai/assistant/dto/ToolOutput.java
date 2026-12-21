package com.ssafy.hotelpms.ai.assistant.dto;

import java.util.List;

public record ToolOutput(
        String tool,
        AnswerTable table,
        Integer count,
        List<Condition> conditions,
        List<Link> links) {
}
