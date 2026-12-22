package com.ssafy.hotelpms.ai.assistant.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable.LinkType;
import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import com.ssafy.hotelpms.ai.assistant.tool.RoomTools.HousekeepingProgressResult;
import com.ssafy.hotelpms.ai.assistant.tool.RoomTools.RoomRow;
import com.ssafy.hotelpms.ai.assistant.tool.RoomTools.RoomStatusResult;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingTaskListResponse;
import com.ssafy.hotelpms.operations.housekeeping.dto.HousekeepingTaskListResponse.StaffSummary;
import com.ssafy.hotelpms.operations.housekeeping.service.HousekeepingTaskQueryService;
import com.ssafy.hotelpms.operations.room.dto.RoomResponse.OutOfOrderSummary;
import com.ssafy.hotelpms.operations.room.dto.RoomStatusResponse;
import com.ssafy.hotelpms.operations.room.dto.RoomStatusResponse.RoomTile;
import com.ssafy.hotelpms.operations.room.dto.RoomStayer;
import com.ssafy.hotelpms.operations.room.service.RoomStatusService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import tools.jackson.databind.json.JsonMapper;

class RoomToolsTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-21");

    RoomStatusService roomStatusService;
    HousekeepingTaskQueryService housekeepingTaskQueryService;
    RoomTools tools;
    AssistantTurn turn;
    ToolContext context;

    @BeforeEach
    void setUp() {
        roomStatusService = mock(RoomStatusService.class);
        housekeepingTaskQueryService = mock(HousekeepingTaskQueryService.class);
        tools = new RoomTools(roomStatusService, housekeepingTaskQueryService);
        turn = new AssistantTurn(1L, TODAY, UUID.randomUUID());
        context = new ToolContext(Map.of(AssistantTurn.KEY, turn));
        when(roomStatusService.findStatus()).thenReturn(status(
                tile("901", 9, "DLX", "CLEAN", "VC", null, null),
                tile("902", 9, "DLX", "DIRTY", "OD", null, stayer()),
                tile("903", 9, "STD", "CLEAN", "OOO", outOfOrder(TODAY), null),
                tile("904", 9, "STD", "CLEAN", "VC", outOfOrder(TODAY.plusDays(7)), null),
                tile("801", 8, "STD", "CLEANING", "VD", null, null)));
    }

    @Test
    @DisplayName("층으로 거르고 상태별 수·고장 수·투숙 수를 미리 센다. 고장은 오늘 고장(OOO)만")
    void filtersByFloorAndCounts() {
        RoomStatusResult result = tools.findRoomStatus(9, null, null, context);

        assertThat(result.totalCount()).isEqualTo(4);
        assertThat(result.byHkStatus()).containsExactlyInAnyOrderEntriesOf(Map.of("CLEAN", 3, "DIRTY", 1));
        assertThat(result.outOfOrderCount()).isEqualTo(1);
        assertThat(result.occupiedCount()).isEqualTo(1);
        assertThat(result.rooms()).extracting(RoomRow::roomNo, RoomRow::outOfOrder)
                .contains(tuple("903", true),
                        tuple("904", false));
    }

    @Test
    @DisplayName("타입·청소 상태는 대소문자와 공백을 가리지 않고, CLEANING도 거른다")
    void filtersByTypeAndStatus() {
        assertThat(tools.findRoomStatus(null, " std ", "clean", context).rooms())
                .extracting(RoomRow::roomNo).containsExactly("903", "904");
        assertThat(tools.findRoomStatus(null, null, "CLEANING", context).rooms())
                .extracting(RoomRow::roomNo).containsExactly("801");
    }

    @Test
    @DisplayName("허용 값 밖의 타입·청소 상태는 모델에 돌려줄 문장으로 막는다")
    void rejectsUnknownCodes() {
        assertThatThrownBy(() -> tools.findRoomStatus(null, "디럭스", null, context))
                .isInstanceOf(ToolInputException.class)
                .hasMessage("객실 타입 값은 DLX, STD, STE, SUP 중 하나로 주십시오.");
        assertThatThrownBy(() -> tools.findRoomStatus(null, null, "청소중", context))
                .isInstanceOf(ToolInputException.class)
                .hasMessageContaining("CLEANING");
    }

    @Test
    @DisplayName("화면용 표·조건·링크를 결과 모음에 쌓는다. 호실 칸은 객실 상태 링크")
    void recordsOutput() {
        tools.findRoomStatus(9, "DLX", null, context);

        ToolOutput output = turn.getOutputs().getFirst();
        assertThat(output.tool()).isEqualTo("findRoomStatus");
        assertThat(output.count()).isEqualTo(2);
        assertThat(output.table().columns().getFirst().linkType()).isEqualTo(LinkType.ROOM);
        assertThat(output.table().rows()).extracting(row -> row.get("roomNo")).containsExactly("901", "902");
        assertThat(output.conditions()).extracting(c -> c.label() + " " + c.value())
                .containsExactly("층 9층", "타입 DLX");
        assertThat(output.links().getFirst().path()).isEqualTo("/rooms/status");
    }

    @Test
    @DisplayName("모델 결과와 화면 표에 메모·투숙객 이름이 없다")
    void noPersonalData() {
        RoomStatusResult result = tools.findRoomStatus(null, null, null, context);

        String json = JsonMapper.builder().build().writeValueAsString(List.of(result, turn.getOutputs()));
        assertThat(json).doesNotContain("홍길동").doesNotContain("메모");
    }

    @Test
    @DisplayName("청소 진행률: 남은 작업 = 미배정 + 배정 + 진행 중, 담당자별 남은 수")
    void housekeepingProgress() {
        when(housekeepingTaskQueryService.findTasks(null)).thenReturn(new HousekeepingTaskListResponse(TODAY, TODAY,
                true, new HousekeepingTaskListResponse.Counts(10, 2, 3, 1, 4), List.of(),
                List.of(new StaffSummary(5L, "hk1", "박미숙", 4, 2, List.of(9)),
                        new StaffSummary(6L, "hk2", "이영희", 4, 2, List.of(8)))));

        HousekeepingProgressResult result = tools.findHousekeepingProgress(context);

        assertThat(result.all()).isEqualTo(10);
        assertThat(result.remaining()).isEqualTo(6);
        assertThat(result.doneOrSkipped()).isEqualTo(4);
        assertThat(result.staff()).extracting(RoomTools.StaffRow::name).containsExactly("박미숙", "이영희");
        ToolOutput output = turn.getOutputs().getFirst();
        assertThat(output.links().getFirst().path()).isEqualTo("/housekeeping/tasks");
        assertThat(output.table().rows()).hasSize(2);
    }

    private static RoomStatusResponse status(RoomTile... tiles) {
        return new RoomStatusResponse(TODAY, null, tiles.length, tiles.length,
                new RoomStatusResponse.Counts(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0), 0, 0, List.of(), List.of(tiles));
    }

    private static RoomTile tile(String roomNo, int floor, String type, String hkStatus, String statusCode,
            OutOfOrderSummary outOfOrder, RoomStayer stayer) {
        return new RoomTile(Long.parseLong(roomNo), roomNo, floor, 1L, type, hkStatus, statusCode, List.of(),
                "메모", false, false, outOfOrder, null, stayer, null);
    }

    private static OutOfOrderSummary outOfOrder(LocalDate start) {
        return new OutOfOrderSummary(1L, start, start.plusDays(1), "에어컨");
    }

    private static RoomStayer stayer() {
        return new RoomStayer(10L, "R261220-0001", "홍길동", TODAY.plusDays(1), null);
    }
}
