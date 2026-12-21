package com.ssafy.hotelpms.ai.assistant.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import com.ssafy.hotelpms.ai.assistant.tool.SalesTools.ChannelSalesResult;
import com.ssafy.hotelpms.ai.assistant.tool.SalesTools.OverbookingResult;
import com.ssafy.hotelpms.ai.assistant.tool.SalesTools.StopSellResult;
import com.ssafy.hotelpms.contract.query.SalesQueryContract;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ChannelSales;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.OverbookingCase;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.StopSell;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

class SalesToolsTest {

    private static final LocalDate FROM = LocalDate.parse("2026-12-21");
    private static final LocalDate TO = LocalDate.parse("2026-12-27");

    SalesQueryContract salesQueryContract;
    SalesTools tools;
    AssistantTurn turn;
    ToolContext context;

    @BeforeEach
    void setUp() {
        salesQueryContract = mock(SalesQueryContract.class);
        tools = new SalesTools(salesQueryContract);
        turn = new AssistantTurn(1L, FROM, UUID.randomUUID());
        context = new ToolContext(Map.of(AssistantTurn.KEY, turn));
    }

    @Test
    @DisplayName("채널별 예약 수·매출과 미리 더한 전체 수·매출, 화면 링크는 같은 기간의 판매된 예약")
    void channelSales() {
        when(salesQueryContract.findChannelSales(FROM, TO)).thenReturn(List.of(
                new ChannelSales("FRONT", 31, 7_215_000L), new ChannelSales("MOCK_OTA", 23, 5_842_000L)));

        ChannelSalesResult result = tools.findChannelSales(FROM.toString(), TO.toString(), context);

        assertThat(result.totalCount()).isEqualTo(54);
        assertThat(result.totalRevenue()).isEqualTo(13_057_000L);
        assertThat(result.bySource()).hasSize(2);
        ToolOutput output = turn.getOutputs().getFirst();
        assertThat(output.table().rows()).hasSize(2);
        assertThat(output.links().getFirst().query()).containsEntry("status", "CONFIRMED,IN_HOUSE,CHECKED_OUT");
        assertThat(output.conditions()).extracting(c -> c.value()).contains("확정·투숙 중·퇴실");
    }

    @Test
    @DisplayName("채널 매출 기간이 1년을 넘으면 ⑧을 부르지 않고 막는다")
    void channelSalesRange() {
        assertThatThrownBy(() -> tools.findChannelSales("2026-01-01", "2027-01-02", context))
                .isInstanceOf(ToolInputException.class);
        verify(salesQueryContract, never()).findChannelSales(any(), any());
    }

    @Test
    @DisplayName("판매 중지는 전체 건수와 타입별 수를 미리 세고 모델에는 20행까지")
    void stopSells() {
        List<StopSell> stopSells = IntStream.range(0, 25)
                .mapToObj(i -> new StopSell(FROM.plusDays(i % 7), i % 5 == 0 ? "STE" : "STD"))
                .toList();
        when(salesQueryContract.findStopSells(FROM, TO)).thenReturn(stopSells);

        StopSellResult result = tools.findStopSells(FROM.toString(), TO.toString(), context);

        assertThat(result.totalCount()).isEqualTo(25);
        assertThat(result.byType()).containsExactly(entry("STD", 20), entry("STE", 5));
        assertThat(result.rows()).hasSize(20);
        assertThat(turn.getOutputs().getFirst().links().getFirst().path()).isEqualTo("/inventory");
    }

    @Test
    @DisplayName("오버부킹은 건수와 초과 객실 합을 미리 세고, 없으면 0건")
    void overbookings() {
        when(salesQueryContract.findOpenOverbookings()).thenReturn(List.of(
                new OverbookingCase(1L, FROM, "STD", 2, "OPEN"), new OverbookingCase(2L, TO, "DLX", 1, "OPEN")));

        OverbookingResult result = tools.findOpenOverbookings(context);

        assertThat(result.totalCount()).isEqualTo(2);
        assertThat(result.totalOverCount()).isEqualTo(3);
        assertThat(turn.getOutputs().getFirst().links()).isEmpty();

        when(salesQueryContract.findOpenOverbookings()).thenReturn(List.of());
        assertThat(tools.findOpenOverbookings(context).totalCount()).isZero();
    }
}
