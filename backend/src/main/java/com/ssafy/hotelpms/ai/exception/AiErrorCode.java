package com.ssafy.hotelpms.ai.exception;

import com.ssafy.hotelpms.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum AiErrorCode implements ErrorCode {

    PROPOSAL_ALREADY_PROCESSED(HttpStatus.CONFLICT, "I001",
            "이미 처리된 제안입니다."),
    PROPOSAL_EXPIRED(HttpStatus.CONFLICT, "I002",
            "대상이 바뀌어 제안이 만료되었습니다. 다시 불러오십시오."),
    ROOM_TAKEN(HttpStatus.UNPROCESSABLE_CONTENT, "I003",
            "호실이 그사이 배정되었습니다. 다른 호실을 고르십시오."),
    ROOM_NOT_ELIGIBLE(HttpStatus.UNPROCESSABLE_CONTENT, "I004",
            "그 호실에는 배정할 수 없습니다. 다른 호실을 고르십시오."),
    NOT_EDITABLE(HttpStatus.UNPROCESSABLE_CONTENT, "I005",
            "이 제안은 그 값을 고쳐 승인할 수 없습니다."),
    ASSIGNEE_NOT_AVAILABLE(HttpStatus.UNPROCESSABLE_CONTENT, "I006",
            "사용 중인 하우스키핑 계정이 아닙니다. 다른 담당자를 고르십시오."),
    APPLY_FAILED(HttpStatus.UNPROCESSABLE_CONTENT, "I007",
            "적용하지 못했습니다."),
    NO_UNASSIGNED_ARRIVALS(HttpStatus.UNPROCESSABLE_CONTENT, "I008",
            "미배정 도착 예약이 없습니다."),
    NO_UNASSIGNED_HK_TASKS(HttpStatus.UNPROCESSABLE_CONTENT, "I009",
            "오늘 미배정 청소 작업이 없습니다."),
    NO_ACTIVE_HOUSEKEEPER(HttpStatus.UNPROCESSABLE_CONTENT, "I010",
            "사용 중인 하우스키핑 계정이 없습니다."),
    ASSISTANT_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "I011",
            "지금은 답을 드리기 어렵습니다. 잠시 후 다시 물어 주십시오."),
    TOOL_CALL_LIMIT(HttpStatus.UNPROCESSABLE_CONTENT, "I012",
            "한 번에 찾을 내용이 많습니다. 날짜나 조건을 좁혀 다시 물어 주십시오."),
    DAILY_CALL_LIMIT(HttpStatus.SERVICE_UNAVAILABLE, "I013",
            "오늘 비서 사용 한도를 모두 썼습니다. 필요한 내용은 각 화면에서 확인하십시오.");

    private final HttpStatus status;
    private final String code;
    private final String message;

    AiErrorCode(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }
}
