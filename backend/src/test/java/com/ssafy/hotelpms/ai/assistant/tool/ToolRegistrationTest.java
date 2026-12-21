package com.ssafy.hotelpms.ai.assistant.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.SalesQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.operations.frontdesk.service.FrontDeskQueryService;
import com.ssafy.hotelpms.operations.guest.service.GuestContractService;
import com.ssafy.hotelpms.operations.housekeeping.service.HousekeepingTaskQueryService;
import com.ssafy.hotelpms.operations.room.service.RoomStatusService;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

class ToolRegistrationTest {

    @Test
    @DisplayName("Spring AI가 조회 도구 9개를 읽고, ToolContext는 모델 스키마에 나오지 않으며 선택 인자는 필수가 아니다")
    void registersNineTools() {
        List<ToolDefinition> definitions = Arrays.stream(ToolCallbacks.from(
                        new RoomTools(mock(RoomStatusService.class), mock(HousekeepingTaskQueryService.class)),
                        new FrontDeskTools(mock(FrontDeskQueryService.class)),
                        new GuestTools(mock(GuestContractService.class), mock(ReservationQueryContract.class)),
                        new ReservationTools(mock(SalesQueryContract.class), mock(ReservationQueryContract.class),
                                mock(RoomTypeQueryContract.class)),
                        new SalesTools(mock(SalesQueryContract.class))))
                .map(ToolCallback::getToolDefinition)
                .toList();

        assertThat(definitions).extracting(ToolDefinition::name).containsExactlyInAnyOrder("findRoomStatus",
                "findHousekeepingProgress", "findFrontList", "searchGuests", "searchReservations",
                "findAvailability", "findChannelSales", "findStopSells", "findOpenOverbookings");
        ToolDefinition roomStatus = definitions.stream()
                .filter(definition -> definition.name().equals("findRoomStatus"))
                .findFirst()
                .orElseThrow();
        assertThat(roomStatus.inputSchema()).contains("floor").doesNotContain("context")
                .doesNotContain("\"required\":[\"floor\"");
        ToolDefinition frontList = definitions.stream()
                .filter(definition -> definition.name().equals("findFrontList"))
                .findFirst()
                .orElseThrow();
        assertThat(frontList.inputSchema()).contains("\"required\"").contains("tab");
    }
}
