package com.ssafy.hotelpms.ai.assistant.tool;

import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable;
import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable.Column;
import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable.LinkType;
import com.ssafy.hotelpms.ai.assistant.dto.Condition;
import com.ssafy.hotelpms.ai.assistant.dto.Link;
import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingTaskListResponse;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingTaskListResponse.Counts;
import com.ssafy.hotelpms.operations.housekeeping.service.HousekeepingTaskQueryService;
import com.ssafy.hotelpms.operations.room.domain.RoomStatusCode;
import com.ssafy.hotelpms.operations.room.dto.RoomStatusResponse.RoomTile;
import com.ssafy.hotelpms.operations.room.service.RoomStatusService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RoomTools {

    private static final Set<String> ROOM_TYPES = Set.of("STD", "SUP", "DLX", "STE");
    private static final Set<String> HK_STATUSES = Set.of("DIRTY", "CLEANING", "CLEAN", "INSPECTED");

    private final RoomStatusService roomStatusService;
    private final HousekeepingTaskQueryService housekeepingTaskQueryService;

    @Tool(description = """
            오늘 영업일 기준 호실별 청소 상태, 고장(오늘 판매 불가), 투숙객 유무를 준다. \
            청소 상태별 수(byHkStatus), 고장 수, 투숙 수를 미리 센다. 조건을 비우면 전체 호실""")
    public RoomStatusResult findRoomStatus(
            @ToolParam(required = false, description = "층(숫자, 예: 9). 비우면 모든 층") Integer floor,
            @ToolParam(required = false, description = "객실 타입 STD, SUP, DLX, STE. 비우면 모든 타입")
            String roomTypeCode,
            @ToolParam(required = false, description = """
                    청소 상태 DIRTY(청소 필요), CLEANING(청소 중), CLEAN(청소 완료), INSPECTED(점검 완료). \
                    비우면 모든 상태""")
            String hkStatus,
            ToolContext context) {
        String type = ToolSupport.code(roomTypeCode, ROOM_TYPES, "객실 타입");
        String status = ToolSupport.code(hkStatus, HK_STATUSES, "청소 상태");
        List<RoomRow> rooms = roomStatusService.findStatus().rooms().stream()
                .filter(tile -> floor == null || tile.floor() == floor)
                .filter(tile -> type == null || type.equals(tile.roomTypeCode()))
                .filter(tile -> status == null || status.equals(tile.hkStatus()))
                .map(RoomTools::roomRow)
                .toList();

        List<Condition> conditions = new ArrayList<>();
        if (floor != null) {
            conditions.add(new Condition("층", floor + "층"));
        }
        if (type != null) {
            conditions.add(new Condition("타입", type));
        }
        if (status != null) {
            conditions.add(new Condition("청소 상태", status));
        }
        List<Column> columns = List.of(new Column("roomNo", "호실", LinkType.ROOM), Column.of("floor", "층"),
                Column.of("roomTypeCode", "타입"), Column.of("hkStatus", "청소 상태"),
                Column.of("outOfOrder", "고장"), Column.of("occupied", "투숙"));
        List<Map<String, Object>> rows = rooms.stream().map(RoomTools::tableRow).toList();
        ToolSupport.turn(context).add(new ToolOutput("findRoomStatus", AnswerTable.of(columns, rows), rooms.size(),
                conditions, List.of(new Link("객실 상태에서 보기", "/rooms/status", Map.of()))));

        Map<String, Integer> byHkStatus = new TreeMap<>();
        rooms.forEach(room -> byHkStatus.merge(room.hkStatus(), 1, Integer::sum));
        int outOfOrderCount = (int) rooms.stream().filter(RoomRow::outOfOrder).count();
        int occupiedCount = (int) rooms.stream().filter(RoomRow::occupied).count();
        return new RoomStatusResult(rooms.size(), byHkStatus, outOfOrderCount, occupiedCount,
                ToolSupport.head(rooms));
    }

    @Tool(description = """
            오늘 영업일 청소 작업 진행률을 준다. 전체, 남은 작업(remaining = 미배정 + 배정 + 진행 중), \
            완료·건너뜀 수와 담당자별 전체·남은 수를 미리 센다""")
    public HousekeepingProgressResult findHousekeepingProgress(ToolContext context) {
        HousekeepingTaskListResponse tasks = housekeepingTaskQueryService.findTasks(null);
        Counts counts = tasks.counts();
        List<StaffRow> staff = tasks.staff().stream()
                .map(member -> new StaffRow(member.name(), member.taskCount(), member.remainingCount()))
                .toList();

        List<Column> columns = List.of(Column.of("name", "담당자"), Column.of("taskCount", "전체"),
                Column.of("remainingCount", "남음"));
        List<Map<String, Object>> rows = staff.stream()
                .map(member -> ToolSupport.row("name", member.name(), "taskCount", member.taskCount(),
                        "remainingCount", member.remainingCount()))
                .toList();
        ToolSupport.turn(context).add(new ToolOutput("findHousekeepingProgress", AnswerTable.of(columns, rows),
                counts.all(), List.of(new Condition("영업일", tasks.businessDate().toString())),
                List.of(new Link("청소 작업에서 보기", "/housekeeping/tasks", Map.of()))));

        int remaining = counts.unassigned() + counts.assigned() + counts.inProgress();
        return new HousekeepingProgressResult(counts.all(), remaining, counts.unassigned(), counts.assigned(),
                counts.inProgress(), counts.done(), ToolSupport.head(staff));
    }

    private static RoomRow roomRow(RoomTile tile) {
        return new RoomRow(tile.roomNo(), tile.floor(), tile.roomTypeCode(), tile.hkStatus(),
                RoomStatusCode.OOO.name().equals(tile.statusCode()), tile.inHouse() != null);
    }

    private static Map<String, Object> tableRow(RoomRow room) {
        return ToolSupport.row("roomNo", room.roomNo(), "floor", room.floor(), "roomTypeCode", room.roomTypeCode(),
                "hkStatus", room.hkStatus(), "outOfOrder", room.outOfOrder(), "occupied", room.occupied());
    }

    public record RoomStatusResult(int totalCount, Map<String, Integer> byHkStatus, int outOfOrderCount,
            int occupiedCount, List<RoomRow> rooms) {
    }

    public record RoomRow(String roomNo, int floor, String roomTypeCode, String hkStatus, boolean outOfOrder,
            boolean occupied) {
    }

    public record HousekeepingProgressResult(int all, int remaining, int unassigned, int assigned, int inProgress,
            int doneOrSkipped, List<StaffRow> staff) {
    }

    public record StaffRow(String name, int taskCount, int remainingCount) {
    }
}
