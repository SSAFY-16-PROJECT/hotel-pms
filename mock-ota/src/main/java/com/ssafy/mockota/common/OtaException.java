package com.ssafy.mockota.common;

import java.util.List;
import org.springframework.http.HttpStatus;

public class OtaException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final Object data;

    public OtaException(HttpStatus status, String code, String message, Object data) {
        super(message);
        this.status = status;
        this.code = code;
        this.data = data;
    }

    public OtaException(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }

    public static OtaException invalid(List<FieldErrorResponse> fields) {
        return new OtaException(HttpStatus.BAD_REQUEST, "C002", "입력값을 확인해 주세요.", fields);
    }

    public static OtaException invalid(String field, String message) {
        return invalid(List.of(new FieldErrorResponse(field, message)));
    }

    public static OtaException notFound(String message) {
        return new OtaException(HttpStatus.NOT_FOUND, "C003", message);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public Object getData() {
        return data;
    }
}
