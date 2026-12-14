package com.ssafy.hotelpms.operations.assignment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "room_assignment")
public class RoomAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long reservationId;

    @Column(nullable = false, updatable = false)
    private long roomId;

    @Column(nullable = false, updatable = false)
    private LocalDate startDate;

    // 그 방을 쓰는 마지막 밤의 다음 날(끝 제외)
    @Column(nullable = false)
    private LocalDate endDate;

    private OffsetDateTime releasedAt;

    @Column(updatable = false)
    private Long assignedBy;

    @Column(nullable = false, updatable = false)
    private OffsetDateTime assignedAt;

    @Column(updatable = false)
    private Long aiProposalId;
}
