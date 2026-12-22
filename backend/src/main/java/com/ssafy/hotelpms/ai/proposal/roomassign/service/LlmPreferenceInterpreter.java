package com.ssafy.hotelpms.ai.proposal.roomassign.service;

import com.ssafy.hotelpms.ai.llm.dto.LlmResult;
import com.ssafy.hotelpms.ai.llm.dto.StructuredCall;
import com.ssafy.hotelpms.ai.llm.prompt.Prompts;
import com.ssafy.hotelpms.ai.llm.service.LlmGateway;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.ArrivalRequest;
import com.ssafy.hotelpms.ai.proposal.roomassign.domain.Preference;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Primary
@Component
class LlmPreferenceInterpreter implements PreferenceInterpreter {

    static final String FEATURE = "AI-1";

    private static final int MAX_INPUT_CHARS = 1800;
    private static final int MAX_TEXT_CHARS = 300;
    private static final int MAX_OUTPUT_TOKENS = 600;

    private final LlmGateway llmGateway;
    private final FallbackPreferenceInterpreter fallback;
    private final Prompts prompts;
    private final JsonMapper jsonMapper;

    LlmPreferenceInterpreter(LlmGateway llmGateway, FallbackPreferenceInterpreter fallback, Prompts prompts,
            JsonMapper jsonMapper) {
        this.llmGateway = llmGateway;
        this.fallback = fallback;
        this.prompts = prompts;
        this.jsonMapper = jsonMapper;
    }

    record Interpretation(List<Item> items) {
    }

    record Item(long reservationId, List<String> tags) {
    }

    @Override
    public Map<Long, Preference> interpret(List<ArrivalRequest> arrivals, UUID batchId, long requestedBy,
            Instant deadline) {
        Map<Long, Preference> preferences = new HashMap<>(
                fallback.interpret(arrivals, batchId, requestedBy, deadline));
        List<ArrivalRequest> withText = arrivals.stream().filter(ArrivalRequest::hasRequestText).toList();

        for (List<Map<String, Object>> chunk : chunks(withText)) {
            Set<Long> ids = chunk.stream().map(row -> (Long) row.get("reservationId")).collect(Collectors.toSet());
            LlmResult<Interpretation> result = llmGateway.structured(new StructuredCall<>(FEATURE, prompts.roomPreference(),
                    jsonMapper.writeValueAsString(chunk), Interpretation.class, MAX_OUTPUT_TOKENS, batchId,
                    requestedBy, deadline, interpretation -> answersExactly(interpretation, ids)));
            if (!result.isPresent()) {
                log.info("선호 해석 물러남: batchId={}, outcome={}, count={}", batchId, result.outcome(), ids.size());
                continue;
            }
            for (Item item : result.value().items()) {
                preferences.put(item.reservationId(),
                        Preference.parsed(item.tags() == null ? List.of() : item.tags()));
            }
        }
        return preferences;
    }

    private static boolean answersExactly(Interpretation interpretation, Set<Long> ids) {
        if (interpretation.items() == null || interpretation.items().size() != ids.size()) {
            return false;
        }
        Set<Long> answered = interpretation.items().stream().map(Item::reservationId).collect(Collectors.toSet());
        return answered.equals(ids);
    }

    private List<List<Map<String, Object>>> chunks(List<ArrivalRequest> arrivals) {
        List<List<Map<String, Object>>> chunks = new ArrayList<>();
        List<Map<String, Object>> current = new ArrayList<>();
        int size = 0;
        for (ArrivalRequest arrival : arrivals) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("reservationId", arrival.reservationId());
            row.put("request", cut(arrival.specialRequest()));
            row.put("memo", cut(arrival.preferenceMemo()));
            int rowSize = jsonMapper.writeValueAsString(row).length();
            if (!current.isEmpty() && size + rowSize > MAX_INPUT_CHARS) {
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

    private static String cut(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return text.length() <= MAX_TEXT_CHARS ? text : text.substring(0, MAX_TEXT_CHARS);
    }
}
