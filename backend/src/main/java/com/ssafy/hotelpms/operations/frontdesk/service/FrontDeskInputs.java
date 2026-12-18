package com.ssafy.hotelpms.operations.frontdesk.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import java.util.List;

final class FrontDeskInputs {

    private FrontDeskInputs() {
    }

    static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    // 필드 오류 응답: Bean Validation과 같은 형식
    static CustomException invalidField(String field, String message) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return new CustomException(errorCode, errorCode.getMessage(), List.of(new FieldErrorResponse(field, message)));
    }
}
