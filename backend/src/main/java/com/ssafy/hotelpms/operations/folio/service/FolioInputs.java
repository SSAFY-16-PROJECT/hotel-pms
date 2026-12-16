package com.ssafy.hotelpms.operations.folio.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import java.util.List;

// 폴리오 입력 검사: Bean Validation으로 못 하는 조건부 규칙
final class FolioInputs {

    private FolioInputs() {
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    // 필드 오류 응답: Bean Validation과 같은 형식
    static CustomException invalidField(String field, String message) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return new CustomException(errorCode, errorCode.getMessage(), List.of(new FieldErrorResponse(field, message)));
    }
}
