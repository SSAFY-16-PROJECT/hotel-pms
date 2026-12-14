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
}
