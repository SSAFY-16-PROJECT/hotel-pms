package com.ssafy.hotelpms.operations.housekeeping.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "housekeeping_task")
public class HousekeepingTask {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long roomId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private HousekeepingTaskType taskType;

    @Column(nullable = false, updatable = false)
    private LocalDate businessDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private HousekeepingTaskStatus status;

    private Long assigneeId;

    private Short seq;

    private OffsetDateTime startedAt;

    private OffsetDateTime doneAt;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private SkipReason skipReason;

    private Long aiProposalId;

    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Version
    private int version;

    public void assign(Long assigneeId, Short seq) {
        this.assigneeId = assigneeId;
        this.seq = assigneeId == null ? null : seq;
        this.status = assigneeId == null ? HousekeepingTaskStatus.UNASSIGNED : HousekeepingTaskStatus.ASSIGNED;
    }

    public void assignByProposal(long assigneeId, short seq, long aiProposalId) {
        assign(assigneeId, seq);
        this.aiProposalId = aiProposalId;
    }

    public void changeSeq(short seq) {
        this.seq = seq;
    }

    public boolean isOpen() {
        return status == HousekeepingTaskStatus.UNASSIGNED || status == HousekeepingTaskStatus.ASSIGNED;
    }

    public void start(OffsetDateTime at) {
        this.status = HousekeepingTaskStatus.IN_PROGRESS;
        this.startedAt = at;
    }

    public void finish(OffsetDateTime at) {
        this.status = HousekeepingTaskStatus.DONE;
        this.doneAt = at;
    }

    public void skip(SkipReason reason, OffsetDateTime at) {
        this.status = HousekeepingTaskStatus.SKIPPED;
        this.skipReason = reason;
        this.doneAt = at;
    }
}
