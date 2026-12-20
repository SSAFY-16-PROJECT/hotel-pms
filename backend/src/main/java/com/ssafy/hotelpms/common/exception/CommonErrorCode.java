package com.ssafy.hotelpms.common.exception;

import org.springframework.http.HttpStatus;

public enum CommonErrorCode implements ErrorCode {

    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "C001", "일시적인 오류가 발생했습니다. 잠시 후 다시 시도하십시오."),
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "C002", "입력값이 올바르지 않습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "C003", "대상을 찾을 수 없습니다."),
    STALE_VERSION(HttpStatus.CONFLICT, "C004", "다른 사람이 먼저 수정했습니다. 새로고침 후 다시 시도하십시오."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "C005", "지원하지 않는 요청 방식입니다."),
    NIGHT_AUDIT_RUNNING(HttpStatus.CONFLICT, "C006", "일 마감 중입니다. 끝난 뒤 다시 시도하십시오."),
    IDEMPOTENCY_CONFLICT(HttpStatus.CONFLICT, "C007", "같은 요청을 다른 내용으로 보낼 수 없습니다. 화면을 새로 여십시오.");

    private final HttpStatus status;
    private final String code;
    private final String message;

    CommonErrorCode(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }

    @Override
    public HttpStatus getStatus() {
        return status;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }
}
