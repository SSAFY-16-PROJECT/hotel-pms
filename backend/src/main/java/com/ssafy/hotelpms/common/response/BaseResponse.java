package com.ssafy.hotelpms.common.response;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.ErrorCode;
import java.util.List;

public record BaseResponse<T>(String code, String message, T data) {

    private static final String SUCCESS = "SUCCESS";

    public static <T> BaseResponse<T> success(T data) {
        return new BaseResponse<>(SUCCESS, "success", data);
    }

    public static BaseResponse<Void> voidSuccess() {
        return new BaseResponse<>(SUCCESS, "success", null);
    }

    public static BaseResponse<Void> fail(ErrorCode errorCode) {
        return fail(errorCode, errorCode.getMessage());
    }

    public static BaseResponse<Void> fail(ErrorCode errorCode, String message) {
        return new BaseResponse<>(errorCode.getCode(), message, null);
    }

    public static <T> BaseResponse<T> fail(ErrorCode errorCode, String message, T data) {
        return new BaseResponse<>(errorCode.getCode(), message, data);
    }

    public static BaseResponse<List<FieldErrorResponse>> invalid(List<FieldErrorResponse> fieldErrors) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return new BaseResponse<>(errorCode.getCode(), errorCode.getMessage(), fieldErrors);
    }
}
