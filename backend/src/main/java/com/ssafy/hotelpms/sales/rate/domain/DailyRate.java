package com.ssafy.hotelpms.sales.rate.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "daily_rate")
public class DailyRate {

    @EmbeddedId
    private DailyRateId id;

    @Column(nullable = false)
    private long amount;

    private Long updatedBy;

    private OffsetDateTime updatedAt;
}
