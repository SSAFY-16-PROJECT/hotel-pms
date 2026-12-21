package com.ssafy.hotelpms.ai.assistant.dto;

import com.ssafy.hotelpms.ai.assistant.domain.AnswerType;
import com.ssafy.hotelpms.ai.proposal.dto.ProposalItem;
import java.time.OffsetDateTime;
import java.util.List;

public record AssistantAnswer(
        AnswerType type,
        String summary,
        Integer count,
        AnswerTable table,
        List<Condition> conditions,
        List<Link> links,
        List<ProposalItem> proposals,
        OffsetDateTime createdAt) {
}
