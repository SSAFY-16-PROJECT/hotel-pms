package com.ssafy.hotelpms.ai.assistant.tool;

import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable;
import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable.Column;
import com.ssafy.hotelpms.ai.assistant.dto.Condition;
import com.ssafy.hotelpms.ai.assistant.dto.Link;
import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import com.ssafy.hotelpms.ai.assistant.tool.ToolSupport.DateRange;
import com.ssafy.hotelpms.contract.query.SalesQueryContract;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ChannelSales;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class SalesTools {

    private static final String SOLD_STATUSES = "CONFIRMED,IN_HOUSE,CHECKED_OUT";

    private final SalesQueryContract salesQueryContract;

    @Tool(description = """
            도착일 기간의 출처별(FRONT 프론트, MOCK_OTA StayLink) 예약 수와 매출(원)을 준다. \
            확정·투숙 중·퇴실 예약만 세고 취소·노쇼는 뺀다. 전체 예약 수와 매출을 미리 더한다""")
    public ChannelSalesResult findChannelSales(
            @ToolParam(description = "도착일 시작 yyyy-MM-dd") String from,
            @ToolParam(description = "도착일 끝 yyyy-MM-dd(포함)") String to,
            ToolContext context) {
        DateRange range = ToolSupport.range(from, to, ToolSupport.MAX_DAYS);
        List<ChannelSales> sales = salesQueryContract.findChannelSales(range.from(), range.to());
        int totalCount = sales.stream().mapToInt(ChannelSales::reservationCount).sum();
        long totalRevenue = sales.stream().mapToLong(ChannelSales::revenue).sum();

        List<Column> columns = List.of(Column.of("source", "출처"), Column.of("reservationCount", "예약 수"),
                Column.of("revenue", "매출(원)"));
        List<Map<String, Object>> rows = sales.stream()
                .map(row -> ToolSupport.row("source", row.source(), "reservationCount", row.reservationCount(),
                        "revenue", row.revenue()))
                .toList();
        ToolSupport.turn(context).add(new ToolOutput("findChannelSales", AnswerTable.of(columns, rows), totalCount,
                List.of(new Condition("도착일", range.from() + " ~ " + range.to()),
                        new Condition("상태", "확정·투숙 중·퇴실")),
                List.of(new Link("예약 목록에서 보기", "/reservations", Map.of("from", range.from().toString(),
                        "to", range.to().toString(), "status", SOLD_STATUSES)))));

        return new ChannelSalesResult(totalCount, totalRevenue, sales.stream()
                .map(row -> new ChannelRow(row.source(), row.reservationCount(), row.revenue()))
                .toList());
    }

    @Tool(description = """
            숙박일 기간에 판매를 막아 둔(판매 중지) 날짜와 객실 타입을 준다(판매 중인 타입만). \
            전체 건수와 타입별 건수를 미리 센다""")
    public StopSellResult findStopSells(
            @ToolParam(description = "숙박일 시작 yyyy-MM-dd") String from,
            @ToolParam(description = "숙박일 끝 yyyy-MM-dd(포함)") String to,
            ToolContext context) {
        DateRange range = ToolSupport.range(from, to, ToolSupport.MAX_DAYS);
        List<StopSellRow> stopSells = salesQueryContract.findStopSells(range.from(), range.to()).stream()
                .map(row -> new StopSellRow(row.date(), row.roomTypeCode()))
                .toList();

        List<Column> columns = List.of(Column.of("date", "숙박일"), Column.of("roomTypeCode", "타입"));
        List<Map<String, Object>> rows = stopSells.stream()
                .map(row -> ToolSupport.row("date", row.date(), "roomTypeCode", row.roomTypeCode()))
                .toList();
        ToolSupport.turn(context).add(new ToolOutput("findStopSells", AnswerTable.of(columns, rows),
                stopSells.size(), List.of(new Condition("숙박일", range.from() + " ~ " + range.to())),
                List.of(new Link("요금·재고에서 보기", "/inventory", Map.of()))));

        return new StopSellResult(stopSells.size(), ToolSupport.countBy(stopSells, StopSellRow::roomTypeCode),
                ToolSupport.head(stopSells));
    }

    @Tool(description = """
            아직 해소되지 않은(OPEN) 오버부킹 건을 준다. 건마다 숙박일, 객실 타입, 초과 객실 수. \
            전체 건수와 초과 객실 수 합을 미리 센다""")
    public OverbookingResult findOpenOverbookings(ToolContext context) {
        List<OverbookingRow> cases = salesQueryContract.findOpenOverbookings().stream()
                .map(row -> new OverbookingRow(row.caseId(), row.date(), row.roomTypeCode(), row.overCount()))
                .toList();

        List<Column> columns = List.of(Column.of("date", "숙박일"), Column.of("roomTypeCode", "타입"),
                Column.of("overCount", "초과 객실"));
        List<Map<String, Object>> rows = cases.stream()
                .map(row -> ToolSupport.row("date", row.date(), "roomTypeCode", row.roomTypeCode(),
                        "overCount", row.overCount()))
                .toList();
        ToolSupport.turn(context).add(new ToolOutput("findOpenOverbookings", AnswerTable.of(columns, rows),
                cases.size(), List.of(new Condition("상태", "해소 전")), List.of()));

        return new OverbookingResult(cases.size(), cases.stream().mapToInt(OverbookingRow::overCount).sum(),
                ToolSupport.head(cases));
    }

    public record ChannelSalesResult(int totalCount, long totalRevenue, List<ChannelRow> bySource) {
    }

    public record ChannelRow(String source, int reservationCount, long revenue) {
    }

    public record StopSellResult(int totalCount, Map<String, Integer> byType, List<StopSellRow> rows) {
    }

    public record StopSellRow(LocalDate date, String roomTypeCode) {
    }

    public record OverbookingResult(int totalCount, int totalOverCount, List<OverbookingRow> cases) {
    }

    public record OverbookingRow(long caseId, LocalDate date, String roomTypeCode, int overCount) {
    }
}
