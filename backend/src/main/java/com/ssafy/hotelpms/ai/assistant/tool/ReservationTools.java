package com.ssafy.hotelpms.ai.assistant.tool;

import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable;
import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable.Column;
import com.ssafy.hotelpms.ai.assistant.dto.AnswerTable.LinkType;
import com.ssafy.hotelpms.ai.assistant.dto.Condition;
import com.ssafy.hotelpms.ai.assistant.dto.Link;
import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import com.ssafy.hotelpms.ai.assistant.tool.ToolSupport.DateRange;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract;
import com.ssafy.hotelpms.contract.inventory.RoomCountContract.RoomCount;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ReservationTools {

    private static final Set<String> ROOM_TYPES = Set.of("STD", "SUP", "DLX", "STE");
    private static final Set<String> SOURCES = Set.of("FRONT", "MOCK_OTA");
    private static final int MAX_AVAILABILITY_DAYS = 14;

    private final ReservationQueryContract reservationQueryContract;
    private final RoomTypeQueryContract roomTypeQueryContract;
    private final RoomCountContract roomCountContract;

    @Tool(description = """
            도착일 기간이나 게스트로 예약을 찾아 준다. 건수, 상태별·출처별 수, 재방문 예약 수(revisitCount)를 \
            미리 센다. 기간으로 찾으면 확정(CONFIRMED)·투숙 중(IN_HOUSE)만 나오고 취소·노쇼·퇴실 예약은 볼 수 없다. \
            guestId로 찾으면 모든 상태가 나온다""")
    public ReservationSearchResult searchReservations(
            @ToolParam(required = false, description = "도착일 시작 yyyy-MM-dd. guestId가 없으면 필수") String from,
            @ToolParam(required = false, description = "도착일 끝 yyyy-MM-dd(포함). guestId가 없으면 필수") String to,
            @ToolParam(required = false, description = "객실 타입 STD, SUP, DLX, STE. 비우면 모든 타입")
            String roomTypeCode,
            @ToolParam(required = false, description = "출처 FRONT(프론트 예약), MOCK_OTA(StayLink 예약). 비우면 모두")
            String source,
            @ToolParam(required = false, description = "searchGuests로 찾은 게스트 번호") Long guestId,
            @ToolParam(required = false, description = "true면 지난 숙박이 1번 이상인 게스트의 예약만")
            Boolean revisitOnly,
            ToolContext context) {
        String type = ToolSupport.code(roomTypeCode, ROOM_TYPES, "객실 타입");
        String channel = ToolSupport.code(source, SOURCES, "출처");
        boolean hasPeriod = from != null || to != null;
        if (guestId == null && !hasPeriod) {
            throw new ToolInputException("도착일 기간(from, to)이나 guestId 중 하나는 주십시오.");
        }
        DateRange range = hasPeriod ? ToolSupport.range(from, to, ToolSupport.MAX_DAYS) : null;

        List<ReservationView> found = guestId != null
                ? reservationQueryContract.findByGuest(guestId)
                : reservationQueryContract.findStaying(range.from(), range.to());
        Map<Long, String> typeCodes = roomTypeQueryContract.findRoomTypes().stream()
                .collect(Collectors.toMap(RoomTypeItem::id, RoomTypeItem::code));
        List<ReservationView> matched = found.stream()
                .filter(view -> range == null || !view.checkInDate().isBefore(range.from())
                        && !view.checkInDate().isAfter(range.to()))
                .filter(view -> type == null || type.equals(typeCodes.get(view.roomTypeId())))
                .filter(view -> channel == null || channel.equals(view.source()))
                .toList();
        Map<Long, Integer> stays = stayCounts(matched);
        List<ReservationRow> rows = matched.stream()
                .map(view -> new ReservationRow(view.reservationNo(), view.guestId(),
                        typeCodes.get(view.roomTypeId()), view.checkInDate(), view.checkOutDate(), view.status(),
                        view.source(), view.totalAmount(), stays.getOrDefault(view.guestId(), 0)))
                .filter(row -> !Boolean.TRUE.equals(revisitOnly) || row.stayCount() > 0)
                .toList();

        List<Condition> conditions = new ArrayList<>();
        if (range != null) {
            conditions.add(new Condition("도착일", range.from() + " ~ " + range.to()));
        }
        if (guestId == null) {
            conditions.add(new Condition("상태", "확정·투숙 중"));
        } else {
            conditions.add(new Condition("게스트", "선택한 게스트"));
        }
        if (type != null) {
            conditions.add(new Condition("타입", type));
        }
        if (channel != null) {
            conditions.add(new Condition("출처", channel));
        }
        if (Boolean.TRUE.equals(revisitOnly)) {
            conditions.add(new Condition("게스트", "재방문만"));
        }
        List<Column> columns = List.of(new Column("reservationNo", "예약번호", LinkType.RESERVATION),
                Column.of("roomTypeCode", "타입"), Column.of("checkInDate", "체크인"),
                Column.of("checkOutDate", "체크아웃"), Column.of("status", "상태"), Column.of("source", "출처"),
                Column.of("totalAmount", "금액(원)"), Column.of("stayCount", "지난 숙박"));
        List<Map<String, Object>> tableRows = rows.stream()
                .map(row -> ToolSupport.row("reservationNo", row.reservationNo(), "roomTypeCode",
                        row.roomTypeCode(), "checkInDate", row.checkInDate(), "checkOutDate", row.checkOutDate(),
                        "status", row.status(), "source", row.source(), "totalAmount", row.totalAmount(),
                        "stayCount", row.stayCount()))
                .toList();
        ToolSupport.turn(context).add(new ToolOutput("searchReservations", AnswerTable.of(columns, tableRows),
                rows.size(), conditions, List.of(new Link("예약 목록에서 보기", "/reservations",
                        listQuery(range, channel, guestId == null)))));

        return new ReservationSearchResult(rows.size(), guestId == null ? "CONFIRMED,IN_HOUSE" : "ALL",
                countBy(rows, ReservationRow::status), countBy(rows, ReservationRow::source),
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
        List<RoomTypeItem> types = roomTypeQueryContract.findRoomTypes().stream()
                .filter(RoomTypeItem::onSale)
                .sorted(Comparator.comparingInt(RoomTypeItem::rank))
                .toList();

        List<AvailabilityRow> rows = new ArrayList<>();
        Map<String, Integer> minAvailable = new LinkedHashMap<>();
        List<String> missing = new ArrayList<>();
        int days = (int) range.from().datesUntil(range.to().plusDays(1)).count();
        for (RoomTypeItem type : types) {
            List<RoomCount> counts = roomCountContract.findCounts(type.id(), range.from(), range.to());
            counts.forEach(count -> rows.add(new AvailabilityRow(count.stayDate(), type.code(),
                    count.roomCount() - count.outOfOrderCount(), count.soldCount(),
                    count.roomCount() - count.outOfOrderCount() - count.soldCount())));
            counts.stream()
                    .mapToInt(count -> count.roomCount() - count.outOfOrderCount() - count.soldCount())
                    .min()
                    .ifPresent(min -> minAvailable.put(type.code(), min));
            if (counts.size() < days) {
                missing.add(type.code());
            }
        }
        rows.sort(Comparator.comparing(AvailabilityRow::date));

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

        // 최대 14일 × 4타입이라 20행으로 자르지 않음
        return new AvailabilityResult(minAvailable, missing, rows);
    }

    private Map<Long, Integer> stayCounts(List<ReservationView> views) {
        List<Long> guestIds = views.stream().map(ReservationView::guestId).distinct().toList();
        if (guestIds.isEmpty()) {
            return Map.of();
        }
        return reservationQueryContract.countStays(guestIds).stream()
                .collect(Collectors.toMap(GuestStayCount::guestId, GuestStayCount::checkedOutCount));
    }

    private static Map<String, Integer> countBy(List<ReservationRow> rows, Function<ReservationRow, String> key) {
        Map<String, Integer> counts = new TreeMap<>();
        rows.forEach(row -> counts.merge(key.apply(row), 1, Integer::sum));
        return counts;
    }

    private static Map<String, String> listQuery(DateRange range, String source, boolean activeOnly) {
        Map<String, String> query = new LinkedHashMap<>();
        if (range != null) {
            query.put("from", range.from().toString());
            query.put("to", range.to().toString());
        }
        if (source != null) {
            query.put("source", source);
        }
        if (activeOnly) {
            query.put("status", "CONFIRMED,IN_HOUSE");
        }
        return query;
    }

    public record ReservationSearchResult(int totalCount, String statuses, Map<String, Integer> byStatus,
            Map<String, Integer> bySource, int revisitCount, List<ReservationRow> rows) {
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
    }

    public record AvailabilityResult(Map<String, Integer> minAvailableByType, List<String> typesWithMissingDates,
            List<AvailabilityRow> rows) {
    }

    public record AvailabilityRow(LocalDate date, String roomTypeCode, int totalRooms, int soldRooms,
            int availableRooms) {
    }
}
