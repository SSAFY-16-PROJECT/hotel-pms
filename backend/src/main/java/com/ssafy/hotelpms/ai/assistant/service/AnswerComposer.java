package com.ssafy.hotelpms.ai.assistant.service;

import com.ssafy.hotelpms.ai.assistant.domain.AnswerType;
import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.domain.FinalAnswer;
import com.ssafy.hotelpms.ai.assistant.domain.FinalAnswer.ReplyType;
import com.ssafy.hotelpms.ai.assistant.domain.FinalAnswer.Screen;
import com.ssafy.hotelpms.ai.assistant.dto.AssistantAnswer;
import com.ssafy.hotelpms.ai.assistant.dto.Link;
import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import com.ssafy.hotelpms.ai.proposal.domain.AiProposal;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalKind;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalPayload;
import com.ssafy.hotelpms.ai.proposal.repository.AiProposalRepository;
import com.ssafy.hotelpms.ai.proposal.service.ProposalViews;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class AnswerComposer {

    private final AiProposalRepository aiProposalRepository;
    private final ProposalViews proposalViews;
    private final JsonMapper jsonMapper;

    public AssistantAnswer answer(AssistantTurn turn, FinalAnswer finalAnswer, OffsetDateTime now) {
        if (!turn.getProposalIds().isEmpty()) {
            return proposals(turn, now);
        }
        AnswerType type = switch (finalAnswer.type()) {
            case ANSWER -> AnswerType.ANSWER;
            case CLARIFY -> AnswerType.CLARIFY;
            case UNSUPPORTED -> AnswerType.UNSUPPORTED;
        };
        Optional<ToolOutput> output = finalAnswer.type() == ReplyType.ANSWER
                ? pick(turn.getOutputs(), finalAnswer.tableFrom())
                : Optional.empty();

        List<Link> links = new ArrayList<>(output.map(ToolOutput::links).orElse(List.of()));
        Screen screen = finalAnswer.screen() == null ? Screen.NONE : finalAnswer.screen();
        if (screen != Screen.NONE && links.stream().noneMatch(link -> link.path().equals(screen.path()))) {
            links.add(new Link(screen.label(), screen.path(), Map.of()));
        }
        return new AssistantAnswer(type, finalAnswer.summary().strip(), output.map(ToolOutput::count).orElse(null),
                output.map(ToolOutput::table).orElse(null), output.map(ToolOutput::conditions).orElse(List.of()),
                links, List.of(), now);
    }

    @Transactional(readOnly = true)
    public AssistantAnswer proposals(AssistantTurn turn, OffsetDateTime now) {
        List<Long> ids = turn.getProposalIds();
        List<AiProposal> proposals = aiProposalRepository.findAllById(ids).stream()
                .sorted(Comparator.comparingInt(proposal -> ids.indexOf(proposal.getId())))
                .toList();
        AiProposal first = proposals.getFirst();
        return new AssistantAnswer(AnswerType.PROPOSAL, proposalSummary(proposals), proposals.size(), null,
                List.of(), List.of(new Link("승인함에서 보기", "/proposals",
                        Map.of("kind", first.getKind().name(), "status", "PROPOSED"))),
                proposalViews.toItems(proposals), now);
    }

    private static Optional<ToolOutput> pick(List<ToolOutput> outputs, String tableFrom) {
        List<ToolOutput> withTable = outputs.stream().filter(output -> output.table() != null).toList();
        if (tableFrom != null && !tableFrom.isBlank()) {
            Optional<ToolOutput> chosen = withTable.stream()
                    .filter(output -> output.tool().equals(tableFrom.strip()))
                    .reduce((before, after) -> after);
            if (chosen.isPresent()) {
                return chosen;
            }
        }
        return withTable.isEmpty() ? Optional.empty() : Optional.of(withTable.getLast());
    }

    private String proposalSummary(List<AiProposal> proposals) {
        List<AiProposal> outOfOrders = byKind(proposals, ProposalKind.OUT_OF_ORDER);
        List<AiProposal> moves = byKind(proposals, ProposalKind.ROOM_MOVE);
        if (!outOfOrders.isEmpty()) {
            ProposalPayload payload = payload(outOfOrders.getFirst());
            StringBuilder summary = new StringBuilder("%s호 고장 처리를 제안으로 등록했습니다."
                    .formatted(payload.text("roomNo")));
            if (!moves.isEmpty()) {
                summary.append(" 투숙객 객실 변경 제안 %d건을 함께 등록했습니다.".formatted(moves.size()));
            }
            long unmovable = payload.list("affectedReservations").stream()
                    .filter(item -> item.longValue("roomMoveProposalId") == null)
                    .count();
            if (unmovable > 0) {
                summary.append(" 옮길 호실이 없는 예약 %d건은 직접 확인하십시오.".formatted(unmovable));
            }
            return summary.toString();
        }
        if (!moves.isEmpty()) {
            return "%s호 객실 변경을 제안으로 등록했습니다.".formatted(payload(moves.getFirst()).text("fromRoomNo"));
        }
        return Stream.of(countText("객실 배정", byKind(proposals, ProposalKind.ROOM_ASSIGN)),
                        countText("청소 배정", byKind(proposals, ProposalKind.HK_ASSIGN)))
                .flatMap(Optional::stream)
                .collect(Collectors.joining(", ", "", "을 승인함에 등록했습니다."));
    }

    private static Optional<String> countText(String label, List<AiProposal> proposals) {
        return proposals.isEmpty() ? Optional.empty()
                : Optional.of("%s 제안 %d건".formatted(label, proposals.size()));
    }

    private static List<AiProposal> byKind(List<AiProposal> proposals, ProposalKind kind) {
        return proposals.stream().filter(proposal -> proposal.getKind() == kind).toList();
    }

    private ProposalPayload payload(AiProposal proposal) {
        return ProposalPayload.of(jsonMapper.readTree(proposal.getPayload()));
    }
}
