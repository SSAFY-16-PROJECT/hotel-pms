package com.ssafy.mockota.common;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("ota")
public record OtaProperties(
        String pmsBaseUrl,
        Pms pms,
        Hotel hotel,
        BigDecimal commissionRate,
        Guest guest) {

    public record Pms(String signingKey) {
    }

    public record Hotel(String code) {
    }

    public record Guest(String tempEmailDomain) {
    }

    public boolean signingKeyConfigured() {
        return pms != null && pms.signingKey() != null && !pms.signingKey().isBlank();
    }

    public String notifUrl() {
        return pmsBaseUrl + "/api/ota/reservation-notifs";
    }
}
