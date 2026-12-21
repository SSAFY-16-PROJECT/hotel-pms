package com.ssafy.hotelpms.ai.assistant.tool;

import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable;
import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable.Column;
import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable.LinkType;
import com.ssafy.hotelpms.ai.assistant.dto.Condition;
import com.ssafy.hotelpms.ai.assistant.dto.Link;
import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import com.ssafy.hotelpms.ai.assistant.tool.ToolSupport.DateRange;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.query.SalesQueryContract;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationPage;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationSearch;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReservationTools {

    private static final Set<String> SOURCES = Set.of("FRONT", "MOCK_OTA");
    private static final Set<String> STATUSES =
            Set.of("CONFIRMED", "IN_HOUSE", "CHECKED_OUT", "CANCELLED", "NO_SHOW");
    private static final int MAX_AVAILABILITY_DAYS = 14;

    private final SalesQueryContract salesQueryContract;
    private final ReservationQueryContract reservationQueryContract;
    private final RoomTypeQueryContract roomTypeQueryContract;

    @Tool(description = """
            예약을 예약번호, 도착일 기간, 게스트 중 하나로 찾아 준다. 전체 건수(totalCount)와 상태별·출처별 수, \
            재방문 예약 수(revisitCount)를 미리 센다. 건수 질문은 totalCount로 답한다. countsComplete가 false면 \
            100건이 넘은 것이고, 세부 수와 revisitOnly로 거른 수는 앞 100건 기준이다""")
    public ReservationSearchResult searchReservations(
            @ToolParam(required = false, description = "도착일 시작 yyyy-MM-dd. 예약번호도 guestId도 없으면 필수")
            String from,
            @ToolParam(required = false, description = "도착일 끝 yyyy-MM-dd(포함). from과 함께")
            String to,
            @ToolParam(required = false, description = """
                    상태 CONFIRMED(확정), IN_HOUSE(투숙 중), CHECKED_OUT(퇴실), CANCELLED(취소), NO_SHOW(노쇼) \
                    중 여러 개. 비우면 모든 상태""")
            List<String> statuses,
            @ToolParam(required = false, description = "객실 타입 STD, SUP, DLX, STE. 비우면 모든 타입")
            String roomTypeCode,
            @ToolParam(required = false, description = "출처 FRONT(프론트 예약), MOCK_OTA(StayLink 예약). 비우면 모두")
            String source,
            @ToolParam(required = false, description = "searchGuests로 찾은 게스트 번호") Long guestId,
            @ToolParam(required = false, description = "예약번호(예: R261218-0003). 주면 다른 조건은 보지 않음")
            String reservationNo,
            @ToolParam(required = false, description = "true면 지난 숙박이 1번 이상인 게스트의 예약만")
            Boolean revisitOnly,
            ToolContext context) {
        ReservationQuery query = ReservationQuery.of(from, to, statuses, roomTypeCode, source, guestId,
                reservationNo, revisitOnly);
        Found found = find(query);
        List<ReservationRow> rows = withStayCounts(found.items(), query.revisitOnly());
        boolean complete = found.totalCount() == found.items().size();
        int totalCount = query.revisitOnly() ? rows.size() : found.totalCount();

        ToolSupport.turn(context).add(new ToolOutput("searchReservations", reservationTable(rows), totalCount,
                query.conditions(), List.of(new Link("예약 목록에서 보기", "/reservations", query.listQuery()))));

        return new ReservationSearchResult(totalCount, query.statusesLabel(), complete,
                ToolSupport.countBy(rows, ReservationRow::status), ToolSupport.countBy(rows, ReservationRow::source),
                (int) rows.stream().filter(row -> row.stayCount() > 0).count(), ToolSupport.head(rows));
    }

    @Tool(description = """
            숙박일별·객실 타입별 프론트 판매 가능 객실 수를 준다(판매 중인 타입만, 최대 14일). \
            여러 날 묵을 때 예약 가능한 수(minAvailableByType)를 미리 센다. 음수면 초과 판매(오버부킹)""")
    public AvailabilityResult findAvailability(
            @ToolParam(description = "숙박일 시작 yyyy-MM-dd") String from,
            @ToolParam(description = "숙박일 끝 yyyy-MM-dd(포함)") String to,
            ToolContext context) {
        DateRange range = ToolSupport.range(from, to, MAX_AVAILABILITY_DAYS);
        List<AvailabilityRow> rows = salesQueryContract.findAvailability(range.from(), range.to()).stream()
                .map(item -> new AvailabilityRow(item.date(), item.roomTypeCode(), item.totalRooms(),
                        item.soldRooms(), item.availableRooms()))
                .toList();

        Map<String, Integer> minAvailable = new LinkedHashMap<>();
        rows.forEach(row -> minAvailable.merge(row.roomTypeCode(), row.availableRooms(), Math::min));
        long days = ChronoUnit.DAYS.between(range.from(), range.to()) + 1;
        Map<String, Long> daysByType = rows.stream()
                .collect(Collectors.groupingBy(AvailabilityRow::roomTypeCode, Collectors.counting()));
        List<String> missing = roomTypeQueryContract.findRoomTypes().stream()
                .filter(RoomTypeItem::onSale)
                .sorted(Comparator.comparingInt(RoomTypeItem::rank))
                .map(RoomTypeItem::code)
                .filter(code -> daysByType.getOrDefault(code, 0L) < days)
                .toList();

        List<Column> columns = List.of(Column.of("date", "숙박일"), Column.of("roomTypeCode", "타입"),
                Column.of("totalRooms", "판매 가능 객실"), Column.of("soldRooms", "판매"),
                Column.of("availableRooms", "남음"));
        List<Map<String, Object>> tableRows = rows.stream()
                .map(row -> ToolSupport.row("date", row.date(), "roomTypeCode", row.roomTypeCode(),
                        "totalRooms", row.totalRooms(), "soldRooms", row.soldRooms(),
                        "availableRooms", row.availableRooms()))
                .toList();
        ToolSupport.turn(context).add(new ToolOutput("findAvailability", AnswerTable.of(columns, tableRows),
                rows.size(), List.of(new Condition("숙박일", range.from() + " ~ " + range.to())),
                List.of(new Link("요금·재고에서 보기", "/inventory", Map.of()))));
        
        return new AvailabilityResult(minAvailable, missing, rows);
    }

    private Found find(ReservationQuery query) {
        if (query.number() != null) {
            return fromPage(salesQueryContract.searchReservations(
                    new ReservationSearch(null, null, List.of(), null, null, null, query.number())));
        }
        if (query.range() != null) {
            return fromPage(salesQueryContract.searchReservations(new ReservationSearch(query.range().from(),
                    query.range().to(), query.statuses(), query.source(), query.type(), query.guestId(), null)));
        }
        return fromGuest(query);
    }

    private Found fromGuest(ReservationQuery query) {
        Map<Long, String> typeCodes = roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, RoomTypeItem::code));
        List<ReservationRow> rows = reservationQueryContract.findByGuest(query.guestId()).stream()
                .filter(view -> query.statuses().isEmpty() || query.statuses().contains(view.status()))
                .filter(view -> query.type() == null || query.type().equals(typeCodes.get(view.roomTypeId())))
                .filter(view -> query.source() == null || query.source().equals(view.source()))
                .map(view -> new ReservationRow(view.reservationNo(), view.guestId(),
                        typeCodes.get(view.roomTypeId()), view.checkInDate(), view.checkOutDate(), view.status(),
                        view.source(), view.totalAmount(), 0))
                .toList();
        return new Found(rows.size(), rows);
    }

    private static Found fromPage(ReservationPage page) {
        return new Found(page.totalCount(), page.items().stream()
                .map(item -> new ReservationRow(item.reservationNo(), item.guestId(), item.roomTypeCode(),
                        item.checkInDate(), item.checkOutDate(), item.status(), item.source(), item.totalAmount(), 0))
                .toList());
    }

    private List<ReservationRow> withStayCounts(List<ReservationRow> rows, boolean revisitOnly) {
        List<Long> guestIds = rows.stream().map(ReservationRow::guestId).distinct().toList();
        Map<Long, Integer> stays = guestIds.isEmpty() ? Map.of()
                : reservationQueryContract.countStays(guestIds).stream()
                        .collect(Collectors.toMap(GuestStayCount::guestId, GuestStayCount::checkedOutCount));
        return rows.stream()
                .map(row -> row.withStayCount(stays.getOrDefault(row.guestId(), 0)))
                .filter(row -> !revisitOnly || row.stayCount() > 0)
                .toList();
    }

    private static AnswerTable reservationTable(List<ReservationRow> rows) {
        List<Column> columns = List.of(new Column("reservationNo", "예약번호", LinkType.RESERVATION),
                Column.of("roomTypeCode", "타입"), Column.of("checkInDate", "체크인"),
                Column.of("checkOutDate", "체크아웃"), Column.of("status", "상태"), Column.of("source", "출처"),
                Column.of("totalAmount", "금액(원)"), Column.of("stayCount", "지난 숙박"));
        return AnswerTable.of(columns, rows.stream()
                .map(row -> ToolSupport.row("reservationNo", row.reservationNo(), "roomTypeCode",
                        row.roomTypeCode(), "checkInDate", row.checkInDate(), "checkOutDate", row.checkOutDate(),
                        "status", row.status(), "source", row.source(), "totalAmount", row.totalAmount(),
                        "stayCount", row.stayCount()))
                .toList());
    }

    private record ReservationQuery(String number, DateRange range, List<String> statuses, String type,
            String source, Long guestId, boolean revisitOnly) {

        static ReservationQuery of(String from, String to, List<String> statuses, String roomTypeCode,
                String source, Long guestId, String reservationNo, Boolean revisitOnly) {
            String number = reservationNo == null || reservationNo.isBlank() ? null : reservationNo.strip();
            boolean hasPeriod = from != null || to != null;
            if (number == null && guestId == null && !hasPeriod) {
                throw new ToolInputException("예약번호, 도착일 기간(from, to), guestId 중 하나는 주십시오.");
            }
            List<String> wanted = statuses == null ? List.of() : statuses.stream()
                    .map(status -> ToolSupport.code(status, STATUSES, "상태"))
                    .filter(Objects::nonNull)
                    .distinct()
                    .toList();
            return new ReservationQuery(number,
                    number == null && hasPeriod ? ToolSupport.range(from, to, ToolSupport.MAX_DAYS) : null,
                    wanted, ToolSupport.code(roomTypeCode, ToolSupport.ROOM_TYPES, "객실 타입"),
                    ToolSupport.code(source, SOURCES, "출처"), guestId, Boolean.TRUE.equals(revisitOnly));
        }

        String statusesLabel() {
            return statuses.isEmpty() ? "ALL" : String.join(",", statuses);
        }

        List<Condition> conditions() {
            List<Condition> conditions = new ArrayList<>();
            if (number != null) {
                conditions.add(new Condition("예약번호", number));
            } else {
                if (range != null) {
                    conditions.add(new Condition("도착일", range.from() + " ~ " + range.to()));
                }
                if (!statuses.isEmpty()) {
                    conditions.add(new Condition("상태", String.join(", ", statuses)));
                }
                if (guestId != null) {
                    conditions.add(new Condition("게스트", "선택한 게스트"));
                }
                if (type != null) {
                    conditions.add(new Condition("타입", type));
                }
                if (source != null) {
                    conditions.add(new Condition("출처", source));
                }
            }
            if (revisitOnly) {
                conditions.add(new Condition("게스트", "재방문만"));
            }
            return conditions;
        }

        Map<String, String> listQuery() {
            Map<String, String> query = new LinkedHashMap<>();
            if (number != null) {
                query.put("q", number);
                return query;
            }
            if (range != null) {
                query.put("from", range.from().toString());
                query.put("to", range.to().toString());
            }
            if (!statuses.isEmpty()) {
                query.put("status", String.join(",", statuses));
            }
            if (source != null) {
                query.put("source", source);
            }
            return query;
        }
    }

    private record Found(int totalCount, List<ReservationRow> items) {
    }

    public record ReservationSearchResult(int totalCount, String statuses, boolean countsComplete,
            Map<String, Integer> byStatus, Map<String, Integer> bySource, int revisitCount,
            List<ReservationRow> rows) {
    }

    public record ReservationRow(
            String reservationNo,
            long guestId,
            String roomTypeCode,
            LocalDate checkInDate,
            LocalDate checkOutDate,
            String status,
            String source,
            long totalAmount,
            int stayCount) {

        ReservationRow withStayCount(int count) {
            return new ReservationRow(reservationNo, guestId, roomTypeCode, checkInDate, checkOutDate, status, source,
                    totalAmount, count);
        }
    }

    public record AvailabilityResult(Map<String, Integer> minAvailableByType, List<String> typesWithMissingDates,
            List<AvailabilityRow> rows) {
    }

    public record AvailabilityRow(LocalDate date, String roomTypeCode, int totalRooms, int soldRooms,
            int availableRooms) {
    }
}
