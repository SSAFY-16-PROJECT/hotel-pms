package com.ssafy.hotelpms.sales.exception;

import com.ssafy.hotelpms.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum SalesErrorCode implements ErrorCode {

    INVALID_STATUS(HttpStatus.CONFLICT, "S001", "예약 상태가 바뀌어 처리할 수 없습니다. 다시 불러오십시오."),
    NO_INVENTORY(HttpStatus.UNPROCESSABLE_CONTENT, "S003", "남은 객실이 없습니다."),
    RANGE_TOO_LARGE(HttpStatus.UNPROCESSABLE_CONTENT, "S008", "한 번에 바꿀 수 있는 기간을 넘었습니다."),
    CODE_DUPLICATE(HttpStatus.UNPROCESSABLE_CONTENT, "S009", "이미 쓰는 코드입니다"),
    RANK_DUPLICATE(HttpStatus.UNPROCESSABLE_CONTENT, "S010", "이미 쓰는 순위입니다"),
    RATE_NOT_POSITIVE(HttpStatus.UNPROCESSABLE_CONTENT, "S011", "요금은 0원보다 커야 합니다"),
    PAST_DATE(HttpStatus.UNPROCESSABLE_CONTENT, "S012", "지난 날짜는 수정할 수 없습니다"),
    OUT_OF_INVENTORY_RANGE(HttpStatus.UNPROCESSABLE_CONTENT, "S013", "재고가 열린 기간(영업일부터 365일) 밖의 날짜입니다"),
    STOP_SELL(HttpStatus.UNPROCESSABLE_CONTENT, "S014", "판매 중지된 날짜가 있습니다."),
    MIN_STAY_NOT_MET(HttpStatus.UNPROCESSABLE_CONTENT, "S015", "최소 숙박 일수보다 짧습니다."),
    OCCUPANCY_EXCEEDED(HttpStatus.UNPROCESSABLE_CONTENT, "S016", "최대 인원을 넘었습니다."),
    NOT_ON_SALE(HttpStatus.UNPROCESSABLE_CONTENT, "S017", "판매 중단된 객실 타입이나 요금제입니다."),
    RATE_MISSING(HttpStatus.UNPROCESSABLE_CONTENT, "S018", "요금이 없는 날짜가 있어 예약할 수 없습니다."),
    QUOTE_CHANGED(HttpStatus.CONFLICT, "S019", "요금이 바뀌었습니다. 다시 조회하십시오."),
    OTA_RESERVATION_LOCKED(HttpStatus.UNPROCESSABLE_CONTENT, "S020", "OTA 예약은 StayLink에서 변경해야 합니다"),
    IN_HOUSE_CANCEL(HttpStatus.UNPROCESSABLE_CONTENT, "S021",
            "투숙 중인 예약은 취소할 수 없습니다. 체크아웃 또는 조기 퇴실로 처리하십시오.");

    private final HttpStatus status;
    private final String code;
    private final String message;

    SalesErrorCode(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }
}
