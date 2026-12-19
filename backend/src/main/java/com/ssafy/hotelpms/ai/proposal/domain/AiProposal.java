package com.ssafy.hotelpms.ai.proposal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "ai_proposal")
public class AiProposal {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private ProposalKind kind;

    @Column(nullable = false, length = 10, updatable = false)
    private String sourceFeature;

    @Column(nullable = false, updatable = false)
    private UUID batchId;

    @Column(length = 20, updatable = false)
    private String targetType;

    @Column(updatable = false)
    private Long targetId;

    @Column(updatable = false)
    private Integer targetVersion;

    @Column(updatable = false)
    private LocalDate targetBusinessDate;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false)
    private String payload;

    @Column(updatable = false)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private ProposalStatus status;

    @Column(updatable = false)
    private OffsetDateTime expiresAt;

    private Long reviewedBy;

    private OffsetDateTime reviewedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    private String approvedPayload;

    private String applyResult;

    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    // 제안 만들기(AP-01·AP-02·비서). 상태 바꾸기는 저장소의 조건부 UPDATE로만 함
    public static AiProposal propose(ProposalTarget target, String sourceFeature, UUID batchId, String payload,
            String reason, OffsetDateTime expiresAt) {
        AiProposal proposal = new AiProposal();
        proposal.kind = target.kind();
        proposal.sourceFeature = sourceFeature;
        proposal.batchId = batchId;
        proposal.targetType = target.type();
        proposal.targetId = target.id();
        proposal.targetVersion = target.version();
        proposal.targetBusinessDate = target.businessDate();
        proposal.payload = payload;
        proposal.reason = reason;
        proposal.status = ProposalStatus.PROPOSED;
        proposal.expiresAt = expiresAt;
        proposal.createdAt = OffsetDateTime.now();
        return proposal;
    }
}
