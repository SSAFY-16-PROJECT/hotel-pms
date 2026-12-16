package com.ssafy.hotelpms.sales.rate.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class DailyRateId implements Serializable {

    @Column(nullable = false)
    private long roomTypeId;

    @Column(nullable = false)
    private long ratePlanId;

    @Column(nullable = false)
    private LocalDate stayDate;
}
