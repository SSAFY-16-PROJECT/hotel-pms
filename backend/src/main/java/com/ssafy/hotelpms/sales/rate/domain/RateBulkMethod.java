package com.ssafy.hotelpms.sales.rate.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

public enum RateBulkMethod {
    SET,
    PERCENT,
    AMOUNT;

    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);

    public long apply(long current, Long amount, BigDecimal rate) {
        return switch (this) {
            case SET -> amount;
            case AMOUNT -> current + amount;
            case PERCENT -> BigDecimal.valueOf(current)
                    .multiply(BigDecimal.ONE.add(rate))
                    .divide(THOUSAND, 0, RoundingMode.HALF_UP)
                    .multiply(THOUSAND)
                    .longValueExact();
        };
    }
}
