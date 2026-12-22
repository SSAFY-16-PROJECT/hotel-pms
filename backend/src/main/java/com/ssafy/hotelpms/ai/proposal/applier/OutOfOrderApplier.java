package com.ssafy.hotelpms.ai.proposal.applier;

import com.ssafy.hotelpms.ai.exception.AiErrorCode;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalKind;
import com.ssafy.hotelpms.ai.proposal.domain.ProposalPayload;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.common.exception.ErrorCode;
import com.ssafy.hotelpms.common.response.FieldErrorResponse;
import com.ssafy.hotelpms.contract.proposal.ProposalApplier;
import com.ssafy.hotelpms.operations.exception.OperationsErrorCode;
import com.ssafy.hotelpms.operations.room.dto.CreateOutOfOrderRequest;
import com.ssafy.hotelpms.operations.room.dto.OutOfOrderResponse;
import com.ssafy.hotelpms.operations.room.service.RoomOutOfOrderService;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class OutOfOrderApplier implements ProposalApplier {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("M월 d일");

    private final RoomOutOfOrderService roomOutOfOrderService;
    private final JsonMapper jsonMapper;

    @Override
    public String kind() {
        return ProposalKind.OUT_OF_ORDER.name();
    }

    @Override
    public String apply(ApprovedProposal approved) {
        ProposalPayload payload = ProposalPayload.of(jsonMapper.readTree(approved.payloadJson()));
        Long roomId = payload.longValue("roomId");
        LocalDate startDate = payload.date("startDate");
        LocalDate endDate = payload.date("endDate");
        if (roomId == null || startDate == null || endDate == null) {
            throw failed("제안에 호실이나 기간이 없습니다.");
        }
        OutOfOrderResponse response;
        try {
            response = roomOutOfOrderService.register(approved.approvedBy(), roomId,
                    new CreateOutOfOrderRequest(startDate, endDate, payload.text("outReason")),
                    "제안 #" + approved.proposalId());
        } catch (CustomException e) {
            throw translate(e);
        }
        String period = startDate.equals(endDate)
                ? DAY.format(startDate)
                : DAY.format(startDate) + "~" + DAY.format(endDate);
        return "%s호를 %s 고장 처리했습니다".formatted(response.roomNo(), period);
    }

    private static CustomException translate(CustomException e) {
        ErrorCode code = e.getErrorCode();
        if (code == OperationsErrorCode.OOO_HAS_ASSIGNMENT) {
            return failed("배정된 예약이 있어 고장 처리할 수 없습니다. 묶인 객실 변경 제안을 먼저 승인하십시오.");
        }
        if (code == OperationsErrorCode.OOO_OVERLAP) {
            return failed("그 기간에 이미 고장이 잡혀 있습니다.");
        }
        if (code == OperationsErrorCode.ROOM_INACTIVE) {
            return failed("사용하지 않는 호실입니다.");
        }
        if (code == CommonErrorCode.NOT_FOUND) {
            return failed("호실을 찾을 수 없습니다.");
        }
        if (code == CommonErrorCode.INVALID_INPUT && e.getDetail() instanceof List<?> errors
                && !errors.isEmpty() && errors.getFirst() instanceof FieldErrorResponse error) {
            return failed(error.message() + ".");
        }
        return e;
    }

    private static CustomException failed(String reason) {
        return new CustomException(AiErrorCode.APPLY_FAILED, "적용하지 못했습니다. " + reason);
    }
}
