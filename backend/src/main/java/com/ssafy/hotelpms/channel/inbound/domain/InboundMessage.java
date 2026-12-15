package com.ssafy.hotelpms.channel.inbound.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
@Table(name = "inbound_message")
public class InboundMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private UUID messageId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, updatable = false)
    private InboundEventType eventType;

    @Column(length = 40, updatable = false)
    private String otaReservationNo;

    @Column(updatable = false)
    private Integer otaRevision;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false)
    private String payload;

    @Column(nullable = false, length = 64, updatable = false)
    private String payloadHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private InboundStatus status;

    private String failReason;

    private Long reservationId;

    private Short responseCode;

    @JdbcTypeCode(SqlTypes.JSON)
    private String responseBody;

    private Short retryCount;

    private OffsetDateTime nextAttemptAt;

    @Column(nullable = false, updatable = false)
    private OffsetDateTime receivedAt;

    private OffsetDateTime processedAt;
}
