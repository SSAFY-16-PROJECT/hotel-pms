package com.ssafy.hotelpms.operations.frontdesk.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "stay")
public class Stay {

    @Id
    private Long reservationId;

    private OffsetDateTime idCheckedAt;

    private Long idCheckedBy;

    private OffsetDateTime checkedInAt;

    private OffsetDateTime checkedOutAt;

    @Column(nullable = false)
    private boolean earlyCheckIn;

    @Column(nullable = false)
    private boolean earlyDeparture;

    private Boolean penaltyWaived;

    private String waiveReason;
}
