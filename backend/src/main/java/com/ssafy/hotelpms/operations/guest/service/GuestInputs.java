package com.ssafy.hotelpms.operations.guest.service;

import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.operations.guest.domain.PhoneNumbers;
import java.util.List;

// 계약 ⑫와 화면 수정이 같이 쓰는 입력 검사
final class GuestInputs {

    private static final int PHONE_MAX_LENGTH = 30;

    private GuestInputs() {
    }

    static String requirePhone(String raw) {
        String phone = PhoneNumbers.normalize(raw);
        if (phone == null || phone.length() > PHONE_MAX_LENGTH) {
            throw invalidField("phone", "전화번호를 확인하십시오");
        }
        return phone;
    }

    static void requireName(String nameKo, String nameEn) {
        if (nameKo == null && nameEn == null) {
            throw invalidField("name", "한글 이름과 영문 이름 중 하나 이상 입력하십시오");
        }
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
