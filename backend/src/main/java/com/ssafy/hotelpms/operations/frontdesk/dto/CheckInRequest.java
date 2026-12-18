package com.ssafy.hotelpms.operations.frontdesk.dto;

import com.ssafy.hotelpms.operations.frontdesk.domain.IdentityCheck;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

// OP-08 요청. phone은 고칠 때만, nameFix는 SAME, actualGuest는 OTHER일 때
public record CheckInRequest(
        @NotNull Integer version,
        Boolean idChecked,
        String phone,
        @Positive(message = "0원보다 큰 금액을 입력하십시오") Long earlyFee,
        @Positive(message = "0원보다 큰 금액을 입력하십시오") Long preauthAmount,
        IdentityCheck identity,
        NameFix nameFix,
        ActualGuest actualGuest) {

    public record NameFix(String nameKo, String nameEn) {
    }

    public record ActualGuest(String name, String phone, String nationality) {
    }
}
