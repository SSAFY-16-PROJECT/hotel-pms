package com.ssafy.hotelpms.ai.assistant.tool;

import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable;
import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable.Column;
import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable.LinkType;
import com.ssafy.hotelpms.ai.assistant.dto.Condition;
import com.ssafy.hotelpms.ai.assistant.dto.Link;
import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import com.ssafy.hotelpms.operations.frontdesk.dto.ArrivalItem;
import com.ssafy.hotelpms.operations.frontdesk.dto.DepartureItem;
import com.ssafy.hotelpms.operations.frontdesk.dto.InHouseItem;
import com.ssafy.hotelpms.operations.frontdesk.service.FrontDeskQueryService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class FrontDeskTools {

    private static final Set<String> TABS = Set.of("ARRIVAL", "DEPARTURE", "IN_HOUSE");
    private static final String CONFIRMED = "CONFIRMED";
    private static final String IN_HOUSE = "IN_HOUSE";

    private final FrontDeskQueryService frontDeskQueryService;

    @Tool(description = """
            오늘 영업일 프론트 목록을 준다. ARRIVAL은 오늘 도착(체크인 전·후), DEPARTURE는 오늘 출발(퇴실 전·후), \
            IN_HOUSE는 지금 투숙 중 전체. 체크인·미배정·퇴실 여부별 건수(counts)를 미리 센다""")
    public FrontListResult findFrontList(
            @ToolParam(description = "목록 ARRIVAL, DEPARTURE, IN_HOUSE 중 하나") String tab,
            @ToolParam(required = false, description = """
                    true면 ARRIVAL에서 체크인 전이고 호실이 정해지지 않은 예약만. 다른 목록에서는 무시""")
            Boolean unassignedOnly,
            ToolContext context) {
        String list = ToolSupport.code(tab, TABS, "목록");
        if (list == null) {
            throw new ToolInputException("목록을 ARRIVAL, DEPARTURE, IN_HOUSE 중 하나로 주십시오.");
        }
        return switch (list) {
            case "ARRIVAL" -> arrivals(Boolean.TRUE.equals(unassignedOnly), context);
            case "DEPARTURE" -> departures(context);
            default -> inHouse(context);
        };
    }

    private FrontListResult arrivals(boolean unassignedOnly, ToolContext context) {
        List<ArrivalItem> all = frontDeskQueryService.findArrivals();
        int checkedIn = (int) all.stream().filter(item -> IN_HOUSE.equals(item.status())).count();
        int unassigned = (int) all.stream().filter(FrontDeskTools::isUnassigned).count();
        List<FrontRow> rows = all.stream()
                .filter(item -> !unassignedOnly || isUnassigned(item))
                .map(item -> new FrontRow(item.reservationNo(), item.guestId(), item.roomTypeCode(),
                        item.room() == null ? null : item.room().roomNo(),
                        item.eta() == null ? null : item.eta().toString(), item.status(), item.visitCount(),
                        null, null, null))
                .toList();

        List<Column> columns = List.of(new Column("reservationNo", "예약번호", LinkType.RESERVATION),
                Column.of("roomTypeCode", "타입"), new Column("roomNo", "호실", LinkType.ROOM),
                Column.of("eta", "도착 예정"), Column.of("status", "상태"), Column.of("visitCount", "방문"));
        List<Condition> conditions = new ArrayList<>(List.of(new Condition("목록", "오늘 도착")));
        if (unassignedOnly) {
            conditions.add(new Condition("호실", "미배정만"));
        }
        addOutput(context, rows, columns, conditions, "arrivals",
                row -> ToolSupport.row("reservationNo", row.reservationNo(), "roomTypeCode", row.roomTypeCode(),
                        "roomNo", row.roomNo(), "eta", row.eta(), "status", row.status(),
                        "visitCount", row.visitCount()));
        return new FrontListResult("ARRIVAL", all.size(), rows.size(),
                Map.of("checkedIn", checkedIn, "notCheckedIn", all.size() - checkedIn, "unassigned", unassigned),
                ToolSupport.head(rows));
    }

    private FrontListResult departures(ToolContext context) {
        List<DepartureItem> all = frontDeskQueryService.findDepartures();
        int notCheckedOut = (int) all.stream().filter(item -> IN_HOUSE.equals(item.status())).count();
        List<FrontRow> rows = all.stream()
                .map(item -> new FrontRow(item.reservationNo(), item.guestId(), item.roomTypeCode(), item.roomNo(),
                        null, item.status(), null, item.balance(), null, null))
                .toList();

        List<Column> columns = List.of(new Column("reservationNo", "예약번호", LinkType.RESERVATION),
                new Column("roomNo", "호실", LinkType.ROOM), Column.of("roomTypeCode", "타입"),
                Column.of("status", "상태"), Column.of("balance", "잔액(원)"));
        addOutput(context, rows, columns, List.of(new Condition("목록", "오늘 출발")), "departures",
                row -> ToolSupport.row("reservationNo", row.reservationNo(), "roomNo", row.roomNo(),
                        "roomTypeCode", row.roomTypeCode(), "status", row.status(), "balance", row.balance()));
        return new FrontListResult("DEPARTURE", all.size(), rows.size(),
                Map.of("notCheckedOut", notCheckedOut, "checkedOut", all.size() - notCheckedOut),
                ToolSupport.head(rows));
    }

    private FrontListResult inHouse(ToolContext context) {
        List<InHouseItem> all = frontDeskQueryService.findInHouse();
        List<FrontRow> rows = all.stream()
                .map(item -> new FrontRow(item.reservationNo(), item.guestId(), item.roomTypeCode(), item.roomNo(),
                        null, IN_HOUSE, null, null, item.amountDue(), item.checkOutDate()))
                .toList();

        List<Column> columns = List.of(new Column("reservationNo", "예약번호", LinkType.RESERVATION),
                new Column("roomNo", "호실", LinkType.ROOM), Column.of("roomTypeCode", "타입"),
                Column.of("checkOutDate", "체크아웃"), Column.of("amountDue", "받을 금액(원)"));
        addOutput(context, rows, columns, List.of(new Condition("목록", "투숙 중")), "inhouse",
                row -> ToolSupport.row("reservationNo", row.reservationNo(), "roomNo", row.roomNo(),
                        "roomTypeCode", row.roomTypeCode(), "checkOutDate", row.checkOutDate(),
                        "amountDue", row.amountDue()));
        return new FrontListResult("IN_HOUSE", all.size(), rows.size(), Map.of(), ToolSupport.head(rows));
    }

    private static boolean isUnassigned(ArrivalItem item) {
        return CONFIRMED.equals(item.status()) && item.room() == null;
    }

    private static void addOutput(ToolContext context, List<FrontRow> rows, List<Column> columns,
            List<Condition> conditions, String screenTab,
            Function<FrontRow, Map<String, Object>> toRow) {
        ToolSupport.turn(context).add(new ToolOutput("findFrontList",
                AnswerTable.of(columns, rows.stream().map(toRow).toList()), rows.size(), conditions,
                List.of(new Link("프론트에서 보기", "/front", Map.of("tab", screenTab)))));
    }

    public record FrontListResult(String tab, int totalCount, int matchedCount, Map<String, Integer> counts,
            List<FrontRow> rows) {
    }

    public record FrontRow(
            String reservationNo,
            long guestId,
            String roomTypeCode,
            String roomNo,
            String eta,
            String status,
            Integer visitCount,
            Long balance,
            Long amountDue,
            LocalDate checkOutDate) {
    }
}
