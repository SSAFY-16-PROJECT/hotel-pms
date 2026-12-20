package com.ssafy.hotelpms.ai.proposal.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import java.util.List;

final class ProposalInputs {

    private ProposalInputs() {
    }

    // 필드 오류 응답: Bean Validation과 같은 형식
    static CustomException invalidField(String field, String message) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return new CustomException(errorCode, errorCode.getMessage(), List.of(new FieldErrorResponse(field, message)));
    }
}
