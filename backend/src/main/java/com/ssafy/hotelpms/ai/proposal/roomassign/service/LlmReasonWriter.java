package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.llm.dto.LlmResult;
import com.ssafy.hotelpms.ai.llm.dto.StructuredCall;
import com.ssafy.hotelpms.ai.llm.prompt.Prompts;
import com.ssafy.hotelpms.ai.llm.service.LlmGateway;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAllocator.Allocation;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomAssignReasons;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomOption;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.RoomScore.Readiness;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Primary
@Component
class LlmReasonWriter implements ReasonWriter {

    static final String FEATURE = "AI-1";
    static final int MAX_REASON_CHARS = 80;

    private static final int MAX_INPUT_CHARS = 1500;
    private static final int MAX_ROWS = 10;
    private static final int MAX_TEXT_CHARS = 100;
    private static final int MAX_OUTPUT_TOKENS = 900;
    private static final Pattern FORBIDDEN = Pattern.compile("(?i)AI|LLM|모델|인공지능|[\\r\\n]");

    private final LlmGateway llmGateway;
    private final TemplateReasonWriter template;
    private final Prompts prompts;
    private final JsonMapper jsonMapper;

    LlmReasonWriter(LlmGateway llmGateway, TemplateReasonWriter template, Prompts prompts, JsonMapper jsonMapper) {
        this.llmGateway = llmGateway;
        this.template = template;
        this.prompts = prompts;
        this.jsonMapper = jsonMapper;
    }

    record Reasons(List<Item> items) {
    }

    record Item(long reservationId, String reason) {
    }

    @Override
    public Map<Long, String> write(List<Allocation> allocations, UUID batchId, long requestedBy, Instant deadline) {
        Map<Long, String> reasons = new HashMap<>(template.write(allocations, batchId, requestedBy, deadline));
        Map<Long, Allocation> byId = allocations.stream()
                .collect(Collectors.toMap(allocation -> allocation.arrival().reservationId(), a -> a));

        for (List<Map<String, Object>> chunk : chunks(allocations)) {
            Set<Long> ids = chunk.stream().map(row -> (Long) row.get("reservationId")).collect(Collectors.toSet());
            LlmResult<Reasons> result = llmGateway.structured(new StructuredCall<>(FEATURE, prompts.roomReason(),
                    jsonMapper.writeValueAsString(chunk), Reasons.class, MAX_OUTPUT_TOKENS, batchId, requestedBy,
                    deadline, answer -> answersExactly(answer, ids)));
            if (!result.isPresent()) {
                log.info("이유 문장 물러남: batchId={}, outcome={}, count={}", batchId, result.outcome(), ids.size());
                continue;
            }
            for (Item item : result.value().items()) {
                Allocation allocation = byId.get(item.reservationId());
                String sentence = clean(item.reason());
                if (allocation.room().readiness() != Readiness.GUEST_STAYING
                        && isAcceptable(sentence, allocation.room().room())
                        && !namesUnmatchedFeature(sentence, allocation)) {
                    reasons.put(item.reservationId(), RoomAssignReasons.withParseNote(allocation, sentence));
                }
            }
        }
        return reasons;
    }

    static boolean isAcceptable(String sentence, RoomOption room) {
        if (sentence == null || sentence.isBlank() || sentence.length() > MAX_REASON_CHARS) {
            return false;
        }
        if (!sentence.contains(room.roomNo() + "호") || FORBIDDEN.matcher(sentence).find()) {
            return false;
        }
        return !room.isUpgrade() || sentence.contains("업그레이드");
    }

    private static boolean namesUnmatchedFeature(String sentence, Allocation allocation) {
        String request = join(allocation.arrival().specialRequest(), allocation.arrival().preferenceMemo());
        return allocation.preference().tags().stream()
                .filter(tag -> !allocation.room().matched().contains(tag))
                .map(tag -> RoomAssignReasons.labels(List.of(tag)))
                .anyMatch(label -> sentence.contains(label) && (request == null || !request.contains(label)));
    }

    private static String clean(String reason) {
        return reason == null ? null : reason.strip();
    }

    private static boolean answersExactly(Reasons answer, Set<Long> ids) {
        if (answer.items() == null || answer.items().size() != ids.size()) {
            return false;
        }
        return answer.items().stream().map(Item::reservationId).collect(Collectors.toSet()).equals(ids);
    }

    private List<List<Map<String, Object>>> chunks(List<Allocation> allocations) {
        List<List<Map<String, Object>>> chunks = new ArrayList<>();
        List<Map<String, Object>> current = new ArrayList<>();
        int size = 0;
        for (Allocation allocation : allocations) {
            Map<String, Object> row = facts(allocation);
            int rowSize = jsonMapper.writeValueAsString(row).length();
            if (!current.isEmpty() && (size + rowSize > MAX_INPUT_CHARS || current.size() >= MAX_ROWS)) {
                chunks.add(current);
                current = new ArrayList<>();
                size = 0;
            }
            current.add(row);
            size += rowSize;
        }
        if (!current.isEmpty()) {
            chunks.add(current);
        }
        return chunks;
    }

    private static Map<String, Object> facts(Allocation allocation) {
        ArrivalRequest arrival = allocation.arrival();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("reservationId", arrival.reservationId());
        row.put("request", cut(join(arrival.specialRequest(), arrival.preferenceMemo())));
        row.put("wanted", allocation.preference().tags().isEmpty() ? null
                : RoomAssignReasons.labels(allocation.preference().tags()));
        row.put("matched", allocation.room().matched().isEmpty() ? null
                : RoomAssignReasons.labels(allocation.room().matched()));
        row.put("room", RoomAssignReasons.target(allocation.room().room()));
        row.put("cleaning", RoomAssignReasons.readiness(allocation.room()));
        row.put("revisit", arrival.revisit());
        row.put("draft", RoomAssignReasons.sentence(allocation));
        return row;
    }

    private static String join(String first, String second) {
        boolean hasFirst = first != null && !first.isBlank();
        boolean hasSecond = second != null && !second.isBlank();
        if (hasFirst && hasSecond) {
            return first + " / " + second;
        }
        return hasFirst ? first : hasSecond ? second : null;
    }

    private static String cut(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= MAX_TEXT_CHARS ? text : text.substring(0, MAX_TEXT_CHARS);
    }
}
