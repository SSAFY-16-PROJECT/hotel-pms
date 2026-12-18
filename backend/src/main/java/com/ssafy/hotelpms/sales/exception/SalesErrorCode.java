package com.ssafy.hotelpms.sales.exception;

import com.ssafy.hotelpms.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum SalesErrorCode implements ErrorCode {

    INVALID_STATUS(HttpStatus.CONFLICT, "S001", "예약 상태가 바뀌어 처리할 수 없습니다. 다시 불러오십시오."),
    RANGE_TOO_LARGE(HttpStatus.UNPROCESSABLE_CONTENT, "S008", "한 번에 바꿀 수 있는 기간을 넘었습니다."),
    CODE_DUPLICATE(HttpStatus.UNPROCESSABLE_CONTENT, "S009", "이미 쓰는 코드입니다"),
    RANK_DUPLICATE(HttpStatus.UNPROCESSABLE_CONTENT, "S010", "이미 쓰는 순위입니다"),
    RATE_NOT_POSITIVE(HttpStatus.UNPROCESSABLE_CONTENT, "S011", "요금은 0원보다 커야 합니다"),
    PAST_DATE(HttpStatus.UNPROCESSABLE_CONTENT, "S012", "지난 날짜는 수정할 수 없습니다"),
    OUT_OF_INVENTORY_RANGE(HttpStatus.UNPROCESSABLE_CONTENT, "S013", "재고가 열린 기간(영업일부터 365일) 밖의 날짜입니다");

    private final HttpStatus status;
    private final String code;
    private final String message;

    SalesErrorCode(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }
}
