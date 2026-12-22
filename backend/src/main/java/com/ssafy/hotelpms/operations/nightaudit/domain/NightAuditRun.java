package com.ssafy.hotelpms.operations.nightaudit.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "night_audit_run")
public class NightAuditRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, updatable = false)
    private LocalDate businessDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private NightAuditTrigger triggerType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private NightAuditStatus status;

    @Column(nullable = false)
    private long runBy;

    private OffsetDateTime startedAt;

    private OffsetDateTime finishedAt;

    @Column(nullable = false)
    private short attemptCount;

    private String lastError;

    private Integer roomsSold;

    private Integer availableRooms;

    private Long roomRevenue;

    private Long penaltyRevenue;

    @Column(precision = 5, scale = 4)
    private BigDecimal occupancy;

    private Long adr;

    private Long revpar;

    @JdbcTypeCode(SqlTypes.JSON)
    private String result;

    public void start(NightAuditTrigger trigger, long actorId) {
        this.triggerType = trigger;
        this.runBy = actorId;
        this.status = NightAuditStatus.RUNNING;
        this.attemptCount++;
        this.startedAt = OffsetDateTime.now();
        this.finishedAt = null;
    }

    public void complete(String result) {
        this.status = NightAuditStatus.DONE;
        this.finishedAt = OffsetDateTime.now();
        this.result = result;
    }

    public void fail(String lastError, String result) {
        this.status = NightAuditStatus.FAILED;
        this.finishedAt = OffsetDateTime.now();
        this.lastError = lastError;
        this.result = result;
    }
}
