package com.ssafy.hotelpms.channel.overbooking.domain;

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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "overbooking_case")
public class OverbookingCase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long roomTypeId;

    @Column(nullable = false, updatable = false)
    private LocalDate stayDate;

    @Column(nullable = false)
    private short overCount;

    @Column(nullable = false)
    private boolean overLimit;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private OverbookingCaseStatus status;

    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    private OffsetDateTime resolvedAt;
}
