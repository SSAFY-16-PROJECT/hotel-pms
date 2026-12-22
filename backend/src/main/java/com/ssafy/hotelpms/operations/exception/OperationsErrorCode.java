package com.ssafy.hotelpms.operations.exception;

import com.ssafy.hotelpms.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum OperationsErrorCode implements ErrorCode {

    ROOM_ALREADY_ASSIGNED(HttpStatus.CONFLICT, "O001",
            "방금 다른 예약에 배정된 호실입니다. 다른 호실을 선택하십시오."),
    ROOM_OUT_OF_ORDER(HttpStatus.CONFLICT, "O002",
            "고장 기간과 겹치는 호실입니다. 다른 호실을 선택하십시오."),
    LOWER_ROOM_TYPE(HttpStatus.UNPROCESSABLE_CONTENT, "O003",
            "예약 타입보다 낮은 타입의 호실은 고를 수 없습니다."),
    OVER_MAX_OCCUPANCY(HttpStatus.UNPROCESSABLE_CONTENT, "O004",
            "예약 인원이 이 타입의 최대 인원보다 많습니다."),
    // 명세 이름 ROOM_INACTIVE는 O062가 먼저 씀
    ASSIGN_ROOM_INACTIVE(HttpStatus.UNPROCESSABLE_CONTENT, "O005",
            "사용하지 않는 호실입니다."),
    ROOM_NOT_READY(HttpStatus.UNPROCESSABLE_CONTENT, "O006",
            "청소가 끝나지 않아 체크인할 수 없습니다. 다른 호실을 배정하거나 청소 완료 후 다시 시도하십시오."),
    NOT_FULLY_ASSIGNED(HttpStatus.UNPROCESSABLE_CONTENT, "O007",
            "숙박 기간 전체에 호실을 배정해야 체크인할 수 있습니다."),
    PHONE_IN_USE(HttpStatus.UNPROCESSABLE_CONTENT, "O008",
            "이 번호를 쓰는 게스트가 있습니다."),
    BALANCE_NOT_ZERO(HttpStatus.UNPROCESSABLE_CONTENT, "O009",
            "잔액이 0원이 아니어서 체크아웃할 수 없습니다."),
    FOLIO_CLOSED(HttpStatus.UNPROCESSABLE_CONTENT, "O010",
            "폴리오가 닫혀 있어 기록할 수 없습니다."),
    FOLIO_NOT_IN_HOUSE(HttpStatus.UNPROCESSABLE_CONTENT, "O011",
            "투숙 중인 예약에만 기록할 수 있습니다."),
    REFUND_LIMIT_EXCEEDED(HttpStatus.UNPROCESSABLE_CONTENT, "O012",
            "환불할 수 있는 금액을 넘었습니다."),
    NOT_REFUNDABLE_ITEM(HttpStatus.UNPROCESSABLE_CONTENT, "O013",
            "환불할 수 있는 결제 항목이 아닙니다."),
    NOT_ADJUSTABLE_ITEM(HttpStatus.UNPROCESSABLE_CONTENT, "O014",
            "조정할 수 없는 항목입니다."),
    ALREADY_ADJUSTED(HttpStatus.CONFLICT, "O015",
            "이미 조정된 항목입니다. 다시 불러오십시오."),
    MOVE_ROOM_NOT_READY(HttpStatus.UNPROCESSABLE_CONTENT, "O018",
            "청소가 끝나지 않아 옮길 수 없습니다. 다른 호실을 고르십시오."),
    NO_NIGHTS_TO_SHORTEN(HttpStatus.UNPROCESSABLE_CONTENT, "O019",
            "오늘 퇴실 예정인 예약입니다. 체크아웃으로 처리하십시오."),
    RECEIPT_NOT_READY(HttpStatus.UNPROCESSABLE_CONTENT, "O020",
            "체크아웃한 뒤에 영수증을 볼 수 있습니다."),

    HK_TRANSITION_NOT_ALLOWED(HttpStatus.UNPROCESSABLE_CONTENT, "O050",
            "지금 상태에서 바꿀 수 없습니다"),
    HK_IN_PROGRESS_EXISTS(HttpStatus.UNPROCESSABLE_CONTENT, "O051",
            "진행 중인 청소 작업이 이미 있습니다"),
    MY_TASK_IN_PROGRESS(HttpStatus.UNPROCESSABLE_CONTENT, "O052",
            "진행 중인 작업을 먼저 끝내십시오"),
    NOT_MY_TASK(HttpStatus.FORBIDDEN, "O053",
            "내 작업이 아닙니다"),
    HK_TASK_CHANGED(HttpStatus.CONFLICT, "O054",
            "작업 상태가 바뀌었습니다. 다시 불러오십시오."),
    HK_TASK_STARTED(HttpStatus.CONFLICT, "O055",
            "청소가 시작되어 바꿀 수 없습니다"),
    NOT_HOUSEKEEPER(HttpStatus.UNPROCESSABLE_CONTENT, "O056",
            "하우스키핑 계정만 담당으로 지정할 수 있습니다"),
    ROOM_TYPE_LOCKED_BY_ASSIGNMENT(HttpStatus.UNPROCESSABLE_CONTENT, "O057",
            "배정된 예약이 있어 타입을 바꿀 수 없습니다"),
    ROOM_TYPE_LOCKED_BY_OOO(HttpStatus.UNPROCESSABLE_CONTENT, "O058",
            "고장 기간이 잡혀 있어 타입을 바꿀 수 없습니다"),
    ROOM_DEACTIVATE_BLOCKED(HttpStatus.UNPROCESSABLE_CONTENT, "O059",
            "배정된 예약이나 고장 기간이 있어 사용을 끌 수 없습니다. 오래 못 쓰는 방은 고장으로 처리하십시오."),
    OOO_HAS_ASSIGNMENT(HttpStatus.UNPROCESSABLE_CONTENT, "O060",
            "배정된 예약을 먼저 다른 호실로 옮기십시오"),
    OOO_OVERLAP(HttpStatus.UNPROCESSABLE_CONTENT, "O061",
            "이미 고장 기간이 잡혀 있습니다"),
    ROOM_INACTIVE(HttpStatus.UNPROCESSABLE_CONTENT, "O062",
            "사용하지 않는 호실입니다"),
    OOO_ALREADY_ENDED(HttpStatus.CONFLICT, "O063",
            "이미 끝났거나 해제된 고장입니다. 다시 불러오십시오."),
    NA_ALREADY_DONE(HttpStatus.CONFLICT, "O064",
            "이미 마감한 영업일입니다"),
    NA_RUNNING(HttpStatus.CONFLICT, "O065",
            "일 마감이 실행 중입니다"),
    NA_PRECHECK_CHANGED(HttpStatus.UNPROCESSABLE_CONTENT, "O066",
            "점검 내용이 바뀌었습니다. 다시 확인하십시오."),
    NA_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "O067",
            "일 마감이 멈췄습니다. 기록을 확인하고 다시 실행하십시오.");

    private final HttpStatus status;
    private final String code;
    private final String message;

    OperationsErrorCode(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }
}
