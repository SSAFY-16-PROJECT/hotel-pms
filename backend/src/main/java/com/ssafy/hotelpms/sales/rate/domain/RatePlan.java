package com.ssafy.hotelpms.sales.rate.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "rate_plan")
public class RatePlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 20)
    private String code;

    @Column(nullable = false, length = 50)
    private String nameKo;

    @Column(nullable = false, length = 50)
    private String nameEn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CancelPolicy cancelPolicy;

    private Short freeCancelDays;

    @Column(nullable = false)
    private boolean onSale;

    public static RatePlan create(String code, String nameKo, String nameEn, CancelPolicy cancelPolicy,
            Short freeCancelDays, boolean onSale) {
        RatePlan plan = new RatePlan();
        plan.code = code;
        plan.nameKo = nameKo;
        plan.nameEn = nameEn;
        plan.cancelPolicy = cancelPolicy;
        plan.freeCancelDays = freeCancelDays;
        plan.onSale = onSale;
        return plan;
    }

    public void update(String nameKo, String nameEn, CancelPolicy cancelPolicy, Short freeCancelDays,
            boolean onSale) {
        this.nameKo = nameKo;
        this.nameEn = nameEn;
        this.cancelPolicy = cancelPolicy;
        this.freeCancelDays = freeCancelDays;
        this.onSale = onSale;
    }
}
