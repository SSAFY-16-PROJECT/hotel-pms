package com.ssafy.hotelpms.sales.exception;

import com.ssafy.hotelpms.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum SalesErrorCode implements ErrorCode {

    CODE_DUPLICATE(HttpStatus.UNPROCESSABLE_CONTENT, "S009", "이미 쓰는 코드입니다"),
    RANK_DUPLICATE(HttpStatus.UNPROCESSABLE_CONTENT, "S010", "이미 쓰는 순위입니다");

    private final HttpStatus status;
    private final String code;
    private final String message;

    SalesErrorCode(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }
}
