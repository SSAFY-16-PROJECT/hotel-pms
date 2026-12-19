package com.ssafy.hotelpms.ai.proposal.domain;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.MissingNode;

// payload(10 5.1) 읽기. 없는 칸·null은 null로
public record ProposalPayload(JsonNode node) {

    public static ProposalPayload of(JsonNode node) {
        return new ProposalPayload(node == null ? MissingNode.getInstance() : node);
    }

    public boolean isEmpty() {
        return node.isMissingNode() || node.isNull() || node.isEmpty();
    }

    public Long longValue(String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asLong();
    }

    public String text(String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }

    public LocalDate date(String field) {
        String value = text(field);
        return value == null ? null : LocalDate.parse(value);
    }

    public LocalTime time(String field) {
        String value = text(field);
        return value == null ? null : LocalTime.parse(value);
    }

    public Integer intValue(String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asInt();
    }

    public Boolean bool(String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asBoolean();
    }

    public List<String> texts(String field) {
        List<String> values = new ArrayList<>();
        JsonNode array = node.get(field);
        if (array != null && array.isArray()) {
            array.forEach(value -> values.add(value.asString()));
        }
        return values;
    }

    public List<ProposalPayload> list(String field) {
        List<ProposalPayload> values = new ArrayList<>();
        JsonNode array = node.get(field);
        if (array != null && array.isArray()) {
            array.forEach(value -> values.add(new ProposalPayload(value)));
        }
        return values;
    }
}
