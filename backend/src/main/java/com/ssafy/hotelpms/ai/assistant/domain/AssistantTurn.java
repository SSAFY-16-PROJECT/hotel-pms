package com.ssafy.hotelpms.ai.assistant.domain;

import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import lombok.Getter;

@Getter
public class AssistantTurn {

    public static final String KEY = "turn";

    private final long userId;
    private final LocalDate businessDate;
    private final UUID batchId;
    private final List<ToolOutput> outputs = new ArrayList<>();
    private final List<Long> proposalIds = new ArrayList<>();

    public AssistantTurn(long userId, LocalDate businessDate, UUID batchId) {
        this.userId = userId;
        this.businessDate = businessDate;
        this.batchId = batchId;
    }

    public void add(ToolOutput output) {
        outputs.add(output);
    }

    public void addProposal(long proposalId) {
        proposalIds.add(proposalId);
    }

    public List<ToolOutput> getOutputs() {
        return Collections.unmodifiableList(outputs);
    }

    public List<Long> getProposalIds() {
        return Collections.unmodifiableList(proposalIds);
    }
}
