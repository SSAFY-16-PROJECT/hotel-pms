package com.ssafy.hotelpms.ai.llm.domain;

import com.ssafy.hotelpms.ai.llm.dto.CallRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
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
@Table(name = "ai_call_log")
public class AiCallLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 10, updatable = false)
    private String feature;

    @Column(length = 80, updatable = false)
    private String model;

    @Column(updatable = false)
    private String inputSummary;

    @Column(updatable = false)
    private String output;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(updatable = false)
    private String toolCalls;

    @Column(updatable = false)
    private Integer latencyMs;

    @Column(updatable = false)
    private Integer promptTokens;

    @Column(updatable = false)
    private Integer completionTokens;

    @Column(nullable = false, updatable = false)
    private boolean success;

    @Column(nullable = false, updatable = false)
    private boolean cached;

    @Column(updatable = false)
    private String error;

    @Column(updatable = false)
    private UUID batchId;

    @Column(updatable = false)
    private Long createdBy;

    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    public static AiCallLog of(CallRecord record, OffsetDateTime createdAt) {
        AiCallLog log = new AiCallLog();
        log.feature = record.feature();
        log.model = record.model();
        log.inputSummary = record.inputSummary();
        log.output = record.output();
        log.toolCalls = record.toolCalls();
        log.latencyMs = record.latencyMs();
        log.promptTokens = record.promptTokens();
        log.completionTokens = record.completionTokens();
        log.success = record.success();
        log.cached = record.cached();
        log.error = record.error();
        log.batchId = record.batchId();
        log.createdBy = record.createdBy();
        log.createdAt = createdAt;
        return log;
    }
}
