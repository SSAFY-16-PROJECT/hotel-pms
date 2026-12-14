package com.ssafy.hotelpms.operations.room.domain;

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
@Table(name = "room_out_of_order")
public class RoomOutOfOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long roomId;

    @Column(nullable = false, updatable = false)
    private LocalDate startDate;

    // 배정과 달리 end_date 포함
    @Column(nullable = false)
    private LocalDate endDate;

    @Column(nullable = false, updatable = false)
    private String reason;

    private OffsetDateTime releasedAt;

    @Column(updatable = false)
    private Long createdBy;

    @Column(nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    public static RoomOutOfOrder create(long roomId, LocalDate startDate, LocalDate endDate, String reason,
            long createdBy) {
        RoomOutOfOrder outOfOrder = new RoomOutOfOrder();
        outOfOrder.roomId = roomId;
        outOfOrder.startDate = startDate;
        outOfOrder.endDate = endDate;
        outOfOrder.reason = reason;
        outOfOrder.createdBy = createdBy;
        outOfOrder.createdAt = OffsetDateTime.now();
        return outOfOrder;
    }

    public boolean isEndedOrReleased(LocalDate businessDate) {
        return releasedAt != null || endDate.isBefore(businessDate);
    }

    public boolean hasStarted(LocalDate businessDate) {
        return startDate.isBefore(businessDate);
    }

    public void endEarly(LocalDate businessDate) {
        this.endDate = businessDate.minusDays(1);
    }

    // 해제 시각은 한 번도 효력이 없었던(시작 전) 고장에만 쓴다(FR-B1-04)
    public void release() {
        this.releasedAt = OffsetDateTime.now();
    }
}
