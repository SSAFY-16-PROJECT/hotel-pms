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

    // 신분증 번호는 저장하지 않고 확인 시각·직원만(D-16)
    public static Stay checkIn(long reservationId, long actorId, OffsetDateTime checkedInAt, boolean earlyCheckIn) {
        Stay stay = new Stay();
        stay.reservationId = reservationId;
        stay.idCheckedAt = checkedInAt;
        stay.idCheckedBy = actorId;
        stay.checkedInAt = checkedInAt;
        stay.earlyCheckIn = earlyCheckIn;
        stay.earlyDeparture = false;
        return stay;
    }

    public void checkOut(OffsetDateTime checkedOutAt) {
        this.checkedOutAt = checkedOutAt;
    }
}
