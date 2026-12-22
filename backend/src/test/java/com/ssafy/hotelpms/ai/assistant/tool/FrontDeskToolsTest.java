package com.ssafy.hotelpms.ai.assistant.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import com.ssafy.hotelpms.ai.assistant.tool.FrontDeskTools.FrontListResult;
import com.ssafy.hotelpms.ai.assistant.tool.FrontDeskTools.FrontRow;
import com.ssafy.hotelpms.operations.frontdesk.dto.ArrivalItem;
import com.ssafy.hotelpms.operations.frontdesk.dto.ArrivalItem.ArrivalRoom;
import com.ssafy.hotelpms.operations.frontdesk.dto.DepartureItem;
import com.ssafy.hotelpms.operations.frontdesk.dto.InHouseItem;
import com.ssafy.hotelpms.operations.frontdesk.service.FrontDeskQueryService;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import tools.jackson.databind.json.JsonMapper;

class FrontDeskToolsTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-21");

    FrontDeskQueryService frontDeskQueryService;
    FrontDeskTools tools;
    AssistantTurn turn;
    ToolContext context;

    @BeforeEach
    void setUp() {
        frontDeskQueryService = mock(FrontDeskQueryService.class);
        tools = new FrontDeskTools(frontDeskQueryService);
        turn = new AssistantTurn(1L, TODAY, UUID.randomUUID());
        context = new ToolContext(Map.of(AssistantTurn.KEY, turn));
        when(frontDeskQueryService.findArrivals()).thenReturn(List.of(
                arrival("R1", "CONFIRMED", "901", 2),
                arrival("R2", "CONFIRMED", null, 0),
                arrival("R3", "IN_HOUSE", "903", 0),
                arrival("R4", "CONFIRMED", null, 1)));
    }

    @Test
    @DisplayName("ARRIVAL: 체크인·미배정 건수를 미리 세고, 미배정은 체크인 전이면서 호실이 없는 예약")
    void arrivalCounts() {
        FrontListResult result = tools.findFrontList("arrival", null, context);

        assertThat(result.totalCount()).isEqualTo(4);
        assertThat(result.matchedCount()).isEqualTo(4);
        assertThat(result.counts()).containsExactlyInAnyOrderEntriesOf(
                Map.of("checkedIn", 1, "notCheckedIn", 3, "unassigned", 2));
        assertThat(result.rows().getFirst().eta()).isEqualTo("15:00");
        assertThat(result.rows().getFirst().visitCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("unassignedOnly면 미배정 행만, 건수는 전체 기준")
    void unassignedOnly() {
        FrontListResult result = tools.findFrontList("ARRIVAL", true, context);

        assertThat(result.rows()).extracting(FrontRow::reservationNo).containsExactly("R2", "R4");
        assertThat(result.totalCount()).isEqualTo(4);
        assertThat(result.matchedCount()).isEqualTo(2);
        assertThat(turn.getOutputs().getFirst().conditions()).extracting(c -> c.value())
                .containsExactly("오늘 도착", "미배정만");
    }

    @Test
    @DisplayName("DEPARTURE: 퇴실 전·후 건수와 잔액")
    void departures() {
        when(frontDeskQueryService.findDepartures()).thenReturn(List.of(
                departure("R5", "IN_HOUSE", 44000), departure("R6", "CHECKED_OUT", 0)));

        FrontListResult result = tools.findFrontList("DEPARTURE", null, context);

        assertThat(result.counts()).containsExactlyInAnyOrderEntriesOf(Map.of("notCheckedOut", 1, "checkedOut", 1));
        assertThat(result.rows().getFirst().balance()).isEqualTo(44000L);
        assertThat(turn.getOutputs().getFirst().links().getFirst().query()).containsEntry("tab", "departures");
    }

    @Test
    @DisplayName("IN_HOUSE: 받을 금액과 체크아웃일, 화면 링크는 inhouse 탭")
    void inHouse() {
        when(frontDeskQueryService.findInHouse()).thenReturn(List.of(new InHouseItem(7L, "R7", "FRONT", 70L,
                "홍길동", "+821012345678", 1L, "905", "DLX", TODAY.minusDays(1), TODAY.plusDays(2), 2, 1L, 0L,
                129000L, "CLEAN", "OC")));

        FrontListResult result = tools.findFrontList("IN_HOUSE", null, context);

        assertThat(result.rows().getFirst().amountDue()).isEqualTo(129000L);
        assertThat(result.rows().getFirst().checkOutDate()).isEqualTo(TODAY.plusDays(2));
        assertThat(turn.getOutputs().getFirst().links().getFirst().query()).containsEntry("tab", "inhouse");
    }

    @Test
    @DisplayName("목록 값이 없거나 틀리면 막는다")
    void rejectsTab() {
        assertThatThrownBy(() -> tools.findFrontList(null, null, context))
                .isInstanceOf(ToolInputException.class);
        assertThatThrownBy(() -> tools.findFrontList("TODAY", null, context))
                .isInstanceOf(ToolInputException.class)
                .hasMessageContaining("ARRIVAL");
    }

    @Test
    @DisplayName("모델 결과와 화면 표에 이름·전화·예약자 이름·특별 요청·OTA 예약번호가 없다")
    void noPersonalData() {
        FrontListResult result = tools.findFrontList("ARRIVAL", null, context);
        ToolOutput output = turn.getOutputs().getFirst();

        String json = JsonMapper.builder().build().writeValueAsString(List.of(result, output));
        assertThat(json).doesNotContain("홍길동").doesNotContain("예약자").doesNotContain("+8210")
                .doesNotContain("고층 부탁").doesNotContain("OTA-");
    }

    private static ArrivalItem arrival(String reservationNo, String status, String roomNo, int visitCount) {
        ArrivalRoom room = roomNo == null ? null : new ArrivalRoom(1L, roomNo, "CLEAN", true, false, null);
        return new ArrivalItem(1L, reservationNo, status, "MOCK_OTA", "OTA-1", LocalTime.of(15, 0), null, 70L,
                "홍길동", "예약자", false, "+821012345678", 2, 0, visitCount, "DLX", "DLX", "고층 부탁", room, null,
                false, null, null, null);
    }

    private static DepartureItem departure(String reservationNo, String status, long balance) {
        return new DepartureItem(1L, reservationNo, status, "FRONT", 70L, "홍길동", "+821012345678", "905", "DLX",
                TODAY.minusDays(2), TODAY, 2, 1L, balance, 0, null);
    }
}
