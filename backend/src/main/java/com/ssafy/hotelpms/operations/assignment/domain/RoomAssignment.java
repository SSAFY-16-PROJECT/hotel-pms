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

    @Column(nullable = false)
    private LocalDate endDate;

    private OffsetDateTime releasedAt;

    @Column(updatable = false)
    private Long assignedBy;

    @Column(nullable = false, updatable = false)
    private OffsetDateTime assignedAt;

    @Column(updatable = false)
    private Long aiProposalId;

    public static RoomAssignment create(long reservationId, long roomId, LocalDate startDate, LocalDate endDate,
            long assignedBy, Long aiProposalId) {
        RoomAssignment assignment = new RoomAssignment();
        assignment.reservationId = reservationId;
        assignment.roomId = roomId;
        assignment.startDate = startDate;
        assignment.endDate = endDate;
        assignment.assignedBy = assignedBy;
        assignment.assignedAt = OffsetDateTime.now();
        assignment.aiProposalId = aiProposalId;
        return assignment;
    }

    public boolean covers(LocalDate night) {
        return !night.isBefore(startDate) && night.isBefore(endDate);
    }

    public void endOn(LocalDate endDate) {
        this.endDate = endDate;
    }

    // 한 번도 쓰지 않은 배정만(D-34)
    public void release() {
        this.releasedAt = OffsetDateTime.now();
    }
}
