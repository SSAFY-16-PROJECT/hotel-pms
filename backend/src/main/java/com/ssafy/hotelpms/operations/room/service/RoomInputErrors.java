package com.ssafy.hotelpms.operations.room.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import java.util.List;

// 서비스에서 찾은 입력 오류도 Bean Validation과 같은 모양(C002, data에 칸별 오류)으로 돌려준다
final class RoomInputErrors {

    private RoomInputErrors() {
    }

    static CustomException invalidField(String field, String message) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return new CustomException(errorCode, errorCode.getMessage(), List.of(new FieldErrorResponse(field, message)));
    }
}
