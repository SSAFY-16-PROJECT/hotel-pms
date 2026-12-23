package com.ssafy.hotelpms.ai.proposal.hkassign.service;

import com.ssafy.hotelpms.ai.llm.dto.LlmResult;
import com.ssafy.hotelpms.ai.llm.dto.StructuredCall;
import com.ssafy.hotelpms.ai.llm.prompt.Prompts;
import com.ssafy.hotelpms.ai.llm.service.LlmGateway;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.CleaningJob;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.HkAssignReasons;
import com.ssafy.hotelpms.ai.proposal.hkassign.domain.HkAssignment;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@Component
@RequiredArgsConstructor
class MemoSummarizer {

    static final String FEATURE = "AI-2";
    static final int MAX_SUMMARY_CHARS = 40;
    static final int MAX_REASON_CHARS = 80;
    private static final int MAX_MEMO_CHARS = 200;
    private static final int MAX_INPUT_CHARS = 1500;
    private static final int MAX_ROWS = 10;
    private static final int MAX_OUTPUT_TOKENS = 900;
    private static final Pattern FORBIDDEN = Pattern.compile("(?i)AI|LLM|모델|인공지능|[\\r\\n]");
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private final LlmGateway llmGateway;
    private final Prompts prompts;
    private final JsonMapper jsonMapper;

    record Notes(List<Item> items) {
    }

    record Item(long taskId, String summary, String reason) {
    }

    record MemoNote(String summary, String reason) {
    }

    Map<Long, MemoNote> summarize(List<HkAssignment> assignments, UUID batchId, long requestedBy, Instant deadline) {
        Map<Long, HkAssignment> byTask = assignments.stream()
                .filter(assignment -> assignment.job().hasMemo())
                .collect(Collectors.toMap(assignment -> assignment.job().taskId(), Function.identity(),
                        (a, b) -> a, LinkedHashMap::new));
        Map<Long, MemoNote> notes = new HashMap<>();
        for (List<Map<String, Object>> chunk : chunks(byTask.values())) {
            Set<Long> ids = chunk.stream().map(row -> (Long) row.get("taskId")).collect(Collectors.toSet());
            LlmResult<Notes> result = llmGateway.structured(new StructuredCall<>(FEATURE, prompts.hkMemo(),
                    jsonMapper.writeValueAsString(chunk), Notes.class, MAX_OUTPUT_TOKENS, batchId, requestedBy,
                    deadline, answer -> answersExactly(answer, ids)));
            if (!result.isPresent()) {
                log.info("메모 요약 물러남: batchId={}, outcome={}, count={}", batchId, result.outcome(), ids.size());
                continue;
            }
            for (Item item : result.value().items()) {
                noteOf(item, byTask.get(item.taskId())).ifPresent(note -> notes.put(item.taskId(), note));
            }
        }
        return notes;
    }

    private List<List<Map<String, Object>>> chunks(Collection<HkAssignment> assignments) {
        List<List<Map<String, Object>>> chunks = new ArrayList<>();
        int size = 0;
        for (HkAssignment assignment : assignments) {
            Map<String, Object> row = facts(assignment);
            int rowSize = jsonMapper.writeValueAsString(row).length();
            if (chunks.isEmpty() || size + rowSize > MAX_INPUT_CHARS || chunks.getLast().size() >= MAX_ROWS) {
                chunks.add(new ArrayList<>());
                size = 0;
            }
            chunks.getLast().add(row);
            size += rowSize;
        }
        return chunks;
    }

    private static Map<String, Object> facts(HkAssignment assignment) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("taskId", assignment.job().taskId());
        row.put("memo", memoOf(assignment.job()));
        row.put("draft", HkAssignReasons.of(assignment));
        return row;
    }

    private static boolean answersExactly(Notes answer, Set<Long> ids) {
        return answer.items() != null && answer.items().size() == ids.size()
                && answer.items().stream().map(Item::taskId).collect(Collectors.toSet()).equals(ids);
    }

    private static Optional<MemoNote> noteOf(Item item, HkAssignment assignment) {
        String memo = memoOf(assignment.job());
        String summary = item.summary() == null ? "" : item.summary().strip();
        if (!isSafe(summary, MAX_SUMMARY_CHARS, memo)) {
            return Optional.empty();
        }
        String reason = item.reason() == null ? "" : item.reason().strip();
        boolean isUsable = !reason.isEmpty() && isSafe(reason, MAX_REASON_CHARS, memo + HkAssignReasons.of(assignment))
                && (!assignment.job().isArrival() || reason.contains(HkAssignReasons.arrivalTime(assignment.job())));
        return Optional.of(new MemoNote(summary.isEmpty() ? null : summary, isUsable ? reason : null));
    }

    private static boolean isSafe(String text, int maxChars, String source) {
        if (text.length() > maxChars || FORBIDDEN.matcher(text).find()) {
            return false;
        }
        Set<String> known = numbersOf(source);
        return known.containsAll(numbersOf(text));
    }

    private static Set<String> numbersOf(String text) {
        return NUMBER.matcher(text).results().map(MatchResult::group).collect(Collectors.toSet());
    }

    private static String memoOf(CleaningJob job) {
        String memo = job.memo().strip();
        return memo.length() <= MAX_MEMO_CHARS ? memo : memo.substring(memo.length() - MAX_MEMO_CHARS);
    }
}
