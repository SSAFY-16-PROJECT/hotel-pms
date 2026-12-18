package com.ssafy.hotelpms.operations.assignment;

import com.ssafy.hotelpms.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

// 계약 ② 거부 흉내: S003은 판매 쪽 구현(#15) 때 SalesErrorCode에 들어감
@Getter
enum SalesRejection implements ErrorCode {

    NO_INVENTORY(HttpStatus.UNPROCESSABLE_CONTENT, "S003", "남은 객실이 없습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;

    SalesRejection(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }
}
