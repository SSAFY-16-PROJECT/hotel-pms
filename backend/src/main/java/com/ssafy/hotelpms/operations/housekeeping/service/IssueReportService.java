package com.ssafy.hotelpms.operations.housekeeping.service;

import com.ssafy.hotelpms.common.audit.domain.AuditAction;
import com.ssafy.hotelpms.common.audit.dto.AuditActor;
import com.ssafy.hotelpms.common.audit.dto.AuditEntry;
import com.ssafy.hotelpms.common.audit.service.AuditLogService;
import com.ssafy.hotelpms.common.auth.dto.LoginUser;
import com.ssafy.hotelpms.common.exception.CommonErrorCode;
import com.ssafy.hotelpms.common.exception.CustomException;
import com.ssafy.hotelpms.operations.frontdesk.domain.StayTimes;
import com.ssafy.hotelpms.operations.housekeeping.dto.IssueReportResponse;
import com.ssafy.hotelpms.operations.room.domain.Room;
import com.ssafy.hotelpms.operations.room.repository.RoomRepository;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// HKM-P02 고장 알리기(OP-64): 호실 메모에 한 줄 덧붙이기만(D-53)
@Service
@RequiredArgsConstructor
public class IssueReportService {

    private static final String AUDIT_TARGET = "ROOM";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final RoomRepository roomRepository;
    private final AuditLogService auditLogService;

    // 행을 잠가 동시에 덧붙인 줄이 서로 지우지 않게 함
    @Transactional
    public IssueReportResponse report(LoginUser user, long roomId, String memo) {
        Room room = roomRepository.findByIdForUpdate(roomId)
                .orElseThrow(() -> new CustomException(CommonErrorCode.NOT_FOUND));
        String content = memo.replaceAll("\\s*[\\r\\n]+\\s*", " ").strip();
        String line = "[%s %s] %s".formatted(StayTimes.now().format(STAMP), user.name(), content);
        Map<String, Object> before = memoOf(room);
        room.appendMemoLine(line);
        auditLogService.record(new AuditEntry(AuditActor.user(user.id()), AuditAction.UPDATE, AUDIT_TARGET,
                roomId, before, memoOf(room), null));
        return new IssueReportResponse(room.getId(), room.getRoomNo(), line);
    }

    private static Map<String, Object> memoOf(Room room) {
        Map<String, Object> fields = new HashMap<>();
        fields.put("memo", room.getMemo());
        return fields;
    }
}
