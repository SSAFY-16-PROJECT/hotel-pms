package com.ssafy.mockota.common;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final String INVALID_MESSAGE = "입력값을 확인해 주세요.";

    @ExceptionHandler(OtaException.class)
    public ResponseEntity<ApiResponse<Object>> handle(OtaException e) {
        return ResponseEntity.status(e.getStatus())
                .body(new ApiResponse<>(e.getCode(), e.getMessage(), e.getData()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Object>> handle(MethodArgumentNotValidException e) {
        List<FieldErrorResponse> fields = e.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldErrorResponse(error.getField(), error.getDefaultMessage()))
                .toList();
        return invalid(fields);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Object>> handle(HttpMessageNotReadableException e) {
        return invalid(List.of(new FieldErrorResponse("body", "요청 형식을 확인해 주세요.")));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiResponse<Object>> handle(MethodArgumentTypeMismatchException e) {
        return invalid(List.of(new FieldErrorResponse(e.getName(), "형식을 확인해 주세요.")));
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiResponse<Object>> handle(HandlerMethodValidationException e) {
        List<FieldErrorResponse> fields = e.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new FieldErrorResponse(
                                result.getMethodParameter().getParameterName(), error.getDefaultMessage())))
                .toList();
        return invalid(fields);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Object>> handle(Exception e) {
        log.error("처리하지 못한 오류", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ApiResponse<>("C001", "잠시 후 다시 시도해 주세요.", null));
    }

    private static ResponseEntity<ApiResponse<Object>> invalid(List<FieldErrorResponse> fields) {
        return ResponseEntity.badRequest().body(new ApiResponse<>("C002", INVALID_MESSAGE, fields));
    }
}
