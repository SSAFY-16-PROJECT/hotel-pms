package com.ssafy.hotelpms.channel.exception;

import com.ssafy.hotelpms.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum ChannelErrorCode implements ErrorCode {

    INVALID_SIGNATURE(HttpStatus.UNAUTHORIZED, "H001", "서명이 올바르지 않습니다."),
    UNMAPPED_PRODUCT(HttpStatus.UNPROCESSABLE_CONTENT, "H002",
            "StayLink 상품이 PMS 상품과 연결되어 있지 않습니다. OTA에서는 이미 확정된 예약입니다."),
    MESSAGE_IN_PROGRESS(HttpStatus.SERVICE_UNAVAILABLE, "H003",
            "같은 메시지를 처리하고 있습니다. 잠시 후 다시 보내십시오."),
    TEMPORARY_FAILURE(HttpStatus.SERVICE_UNAVAILABLE, "H004", "일시적인 오류로 처리하지 못했습니다. 다시 보내십시오."),
    NEEDS_REVIEW(HttpStatus.UNPROCESSABLE_CONTENT, "H011", "투숙 중 예약에 온 통보입니다. 확인 후 반영으로 처리하십시오."),
    NO_ORIGINAL(HttpStatus.UNPROCESSABLE_CONTENT, "H019", "원 예약 없음: 신규 통보가 오지 않았습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;

    ChannelErrorCode(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }
}
