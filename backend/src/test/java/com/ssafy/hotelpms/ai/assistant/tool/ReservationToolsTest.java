package com.ssafy.hotelpms.ai.assistant.tool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.hotelpms.ai.assistant.domain.AssistantTurn;
import com.ssafy.hotelpms.ai.assistant.dto.ToolOutput;
import com.ssafy.hotelpms.ai.assistant.tool.ReservationTools.AvailabilityResult;
import com.ssafy.hotelpms.ai.assistant.tool.ReservationTools.AvailabilityRow;
import com.ssafy.hotelpms.ai.assistant.tool.ReservationTools.ReservationRow;
import com.ssafy.hotelpms.ai.assistant.tool.ReservationTools.ReservationSearchResult;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract;
import com.ssafy.hotelpms.contract.query.RoomTypeQueryContract.RoomTypeItem;
import com.ssafy.hotelpms.contract.query.SalesQueryContract;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.Availability;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationItem;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationPage;
import com.ssafy.hotelpms.contract.query.SalesQueryContract.ReservationSearch;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.GuestStayCount;
import com.ssafy.hotelpms.contract.reservation.ReservationQueryContract.ReservationView;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import tools.jackson.databind.json.JsonMapper;

class ReservationToolsTest {

    private static final LocalDate FROM = LocalDate.parse("2026-12-21");
    private static final LocalDate TO = LocalDate.parse("2026-12-27");

    SalesQueryContract salesQueryContract;
    ReservationQueryContract reservationQueryContract;
    RoomTypeQueryContract roomTypeQueryContract;
    ReservationTools tools;
    AssistantTurn turn;
    ToolContext context;

    @BeforeEach
    void setUp() {
        salesQueryContract = mock(SalesQueryContract.class);
        reservationQueryContract = mock(ReservationQueryContract.class);
        roomTypeQueryContract = mock(RoomTypeQueryContract.class);
        tools = new ReservationTools(salesQueryContract, reservationQueryContract, roomTypeQueryContract);
        turn = new AssistantTurn(1L, FROM, UUID.randomUUID());
        context = new ToolContext(Map.of(AssistantTurn.KEY, turn));
        when(roomTypeQueryContract.findRoomTypes()).thenReturn(List.of(
                new RoomTypeItem(1L, "STD", "스탠다드", 1, 3, true),
                new RoomTypeItem(3L, "DLX", "디럭스", 3, 4, true),
                new RoomTypeItem(4L, "STE", "스위트", 4, 4, false)));
        when(reservationQueryContract.countStays(anyCollection()))
                .thenReturn(List.of(new GuestStayCount(71L, 2, FROM.minusMonths(1))));
    }

    @Test
    @DisplayName("기간 검색은 ⑧에 기간·상태·타입·출처·게스트를 넘기고, 상태별·출처별·재방문 수를 미리 센다")
    void searchesByPeriod() {
        when(salesQueryContract.searchReservations(any())).thenReturn(page(3,
                item("R1", "CONFIRMED", "MOCK_OTA", 71L, "DLX"),
                item("R2", "CANCELLED", "FRONT", 72L, "DLX"),
                item("R3", "NO_SHOW", "MOCK_OTA", 73L, "DLX")));

        ReservationSearchResult result = tools.searchReservations(FROM.toString(), TO.toString(),
                List.of("cancelled", "NO_SHOW", "CANCELLED"), "dlx", null, null, null, null, context);

        ReservationSearch search = captured();
        assertThat(search.from()).isEqualTo(FROM);
        assertThat(search.to()).isEqualTo(TO);
        assertThat(search.statuses()).containsExactly("CANCELLED", "NO_SHOW");
        assertThat(search.roomTypeCode()).isEqualTo("DLX");
        assertThat(search.reservationNo()).isNull();
        assertThat(result.totalCount()).isEqualTo(3);
        assertThat(result.countsComplete()).isTrue();
        assertThat(result.statuses()).isEqualTo("CANCELLED,NO_SHOW");
        assertThat(result.byStatus()).containsExactly(entry("CANCELLED", 1), entry("CONFIRMED", 1),
                entry("NO_SHOW", 1));
        assertThat(result.bySource()).containsExactly(entry("FRONT", 1), entry("MOCK_OTA", 2));
        assertThat(result.revisitCount()).isEqualTo(1);
        assertThat(result.rows().getFirst().stayCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("예약번호를 주면 그 번호만 ⑧로 찾고 기간 등 다른 조건은 넘기지 않는다")
    void searchesByReservationNo() {
        when(salesQueryContract.searchReservations(any())).thenReturn(page(1,
                item("R261218-0003", "CONFIRMED", "FRONT", 72L, "STD")));

        ReservationSearchResult result = tools.searchReservations(FROM.toString(), TO.toString(), List.of("NO_SHOW"),
                null, null, null, " R261218-0003 ", null, context);

        ReservationSearch search = captured();
        assertThat(search.reservationNo()).isEqualTo("R261218-0003");
        assertThat(search.from()).isNull();
        assertThat(search.statuses()).isEmpty();
        assertThat(result.rows()).extracting(ReservationRow::status).containsExactly("CONFIRMED");
        ToolOutput output = turn.getOutputs().getFirst();
        assertThat(output.conditions()).extracting(c -> c.label()).containsExactly("예약번호");
        assertThat(output.links().getFirst().query()).containsExactly(entry("q", "R261218-0003"));
    }

    @Test
    @DisplayName("기간 없는 게스트 검색은 ⑤로 모든 상태를 찾고 상태·타입·출처는 도구가 거른다")
    void searchesByGuestWithoutPeriod() {
        when(reservationQueryContract.findByGuest(71L)).thenReturn(List.of(
                view("R9", "CANCELLED", "FRONT", 71L, 1L),
                view("R8", "CHECKED_OUT", "FRONT", 71L, 1L),
                view("R7", "CHECKED_OUT", "MOCK_OTA", 71L, 3L)));

        ReservationSearchResult all = tools.searchReservations(null, null, null, null, null, 71L, null, null,
                context);
        ReservationSearchResult checkedOutStd = tools.searchReservations(null, null, List.of("CHECKED_OUT"), "STD",
                "FRONT", 71L, null, null, context);

        assertThat(all.rows()).extracting(ReservationRow::reservationNo).containsExactly("R9", "R8", "R7");
        assertThat(all.statuses()).isEqualTo("ALL");
        assertThat(checkedOutStd.rows()).extracting(ReservationRow::reservationNo).containsExactly("R8");
        verify(salesQueryContract, never()).searchReservations(any());
    }

    @Test
    @DisplayName("게스트와 기간을 함께 주면 ⑧로 찾는다")
    void searchesByGuestInPeriod() {
        when(salesQueryContract.searchReservations(any())).thenReturn(page(0));

        tools.searchReservations(FROM.toString(), TO.toString(), null, null, "MOCK_OTA", 71L, null, null, context);

        assertThat(captured().guestId()).isEqualTo(71L);
        assertThat(captured().source()).isEqualTo("MOCK_OTA");
        verify(reservationQueryContract, never()).findByGuest(anyLong());
    }

    @Test
    @DisplayName("100건이 넘으면 totalCount는 전체, 세부 수는 앞 100건 기준이라 countsComplete가 false")
    void moreThanHundred() {
        ReservationItem[] items = IntStream.range(0, 100)
                .mapToObj(i -> item("R" + i, "CONFIRMED", "FRONT", 100L + i, "STD"))
                .toArray(ReservationItem[]::new);
        when(salesQueryContract.searchReservations(any())).thenReturn(page(150, items));

        ReservationSearchResult result = tools.searchReservations(FROM.toString(), TO.toString(), null, null, null,
                null, null, null, context);

        assertThat(result.totalCount()).isEqualTo(150);
        assertThat(result.countsComplete()).isFalse();
        assertThat(result.byStatus()).containsExactly(entry("CONFIRMED", 100));
        assertThat(result.rows()).hasSize(20);
        assertThat(turn.getOutputs().getFirst().count()).isEqualTo(150);
    }

    @Test
    @DisplayName("재방문만 거르면 totalCount는 거른 수")
    void revisitOnly() {
        when(salesQueryContract.searchReservations(any())).thenReturn(page(2,
                item("R1", "CONFIRMED", "MOCK_OTA", 71L, "DLX"),
                item("R2", "CONFIRMED", "FRONT", 72L, "DLX")));

        ReservationSearchResult result = tools.searchReservations(FROM.toString(), TO.toString(), null, null, null,
                null, null, true, context);

        assertThat(result.totalCount()).isEqualTo(1);
        assertThat(result.rows()).extracting(ReservationRow::reservationNo).containsExactly("R1");
        assertThat(turn.getOutputs().getFirst().conditions()).extracting(c -> c.value()).contains("재방문만");
    }

    @Test
    @DisplayName("찾을 조건이 없거나, 기간이 1년을 넘거나, 날짜·상태·출처 값이 틀리면 ⑧을 부르지 않고 막는다")
    void rejectsBadInput() {
        assertThatThrownBy(() -> search(null, null, null, null))
                .isInstanceOf(ToolInputException.class).hasMessageContaining("guestId");
        assertThatThrownBy(() -> search("2026-01-01", "2027-01-02", null, null))
                .isInstanceOf(ToolInputException.class).hasMessage("기간을 366일 이내로 줄이십시오.");
        assertThatThrownBy(() -> search("12/21", TO.toString(), null, null))
                .isInstanceOf(ToolInputException.class).hasMessage("날짜는 2026-12-21 모양으로 주십시오.");
        assertThatThrownBy(() -> search(TO.toString(), FROM.toString(), null, null))
                .isInstanceOf(ToolInputException.class).hasMessage("시작일이 끝일보다 늦습니다.");
        assertThatThrownBy(() -> search(FROM.toString(), TO.toString(), List.of("취소"), null))
                .isInstanceOf(ToolInputException.class).hasMessageContaining("NO_SHOW");
        assertThatThrownBy(() -> search(FROM.toString(), TO.toString(), null, "WEB"))
                .isInstanceOf(ToolInputException.class).hasMessageContaining("MOCK_OTA");
        verify(salesQueryContract, never()).searchReservations(any());
    }

    @Test
    @DisplayName("화면 링크는 같은 기간·상태·출처의 예약 목록, 결과에 개인정보가 없다")
    void recordsOutputWithoutPersonalData() {
        when(reservationQueryContract.findByGuest(71L))
                .thenReturn(List.of(view("R9", "CANCELLED", "FRONT", 71L, 1L)));
        when(salesQueryContract.searchReservations(any())).thenReturn(page(1,
                item("R1", "CONFIRMED", "MOCK_OTA", 71L, "DLX")));

        ReservationSearchResult byPeriod = tools.searchReservations(FROM.toString(), TO.toString(),
                List.of("CONFIRMED", "IN_HOUSE"), null, "MOCK_OTA", null, null, null, context);
        ReservationSearchResult byGuest = tools.searchReservations(null, null, null, null, null, 71L, null, null,
                context);

        assertThat(turn.getOutputs().getFirst().links().getFirst().query()).containsExactly(
                entry("from", "2026-12-21"), entry("to", "2026-12-27"), entry("status", "CONFIRMED,IN_HOUSE"),
                entry("source", "MOCK_OTA"));
        String json = JsonMapper.builder().build()
                .writeValueAsString(List.of(byPeriod, byGuest, turn.getOutputs()));
        assertThat(json).doesNotContain("예약자").doesNotContain("고층 부탁").doesNotContain("OTA-");
    }

    @Test
    @DisplayName("남은 객실은 ⑧ 결과를 그대로 쓰고, 여러 날 예약 가능한 수와 빠진 날짜가 있는 타입을 미리 센다")
    void availability() {
        when(salesQueryContract.findAvailability(FROM, FROM.plusDays(1))).thenReturn(List.of(
                new Availability(FROM, "STD", 39, 30, 9),
                new Availability(FROM, "DLX", 12, 13, -1),
                new Availability(FROM.plusDays(1), "STD", 39, 36, 3)));

        AvailabilityResult result = tools.findAvailability(FROM.toString(), FROM.plusDays(1).toString(), context);

        assertThat(result.rows()).extracting(AvailabilityRow::date, AvailabilityRow::roomTypeCode,
                AvailabilityRow::availableRooms)
                .containsExactly(tuple(FROM, "STD", 9), tuple(FROM, "DLX", -1), tuple(FROM.plusDays(1), "STD", 3));
        assertThat(result.minAvailableByType()).containsExactly(entry("STD", 3), entry("DLX", -1));
        assertThat(result.typesWithMissingDates()).containsExactly("DLX");
        assertThat(turn.getOutputs().getFirst().links().getFirst().path()).isEqualTo("/inventory");
    }

    @Test
    @DisplayName("남은 객실은 14일까지, 모든 행을 모델에 준다")
    void availabilityLimit() {
        when(salesQueryContract.findAvailability(any(), any())).thenAnswer(invocation -> {
            LocalDate from = invocation.getArgument(0);
            LocalDate to = invocation.getArgument(1);
            return from.datesUntil(to.plusDays(1))
                    .flatMap(date -> Stream.of(new Availability(date, "STD", 40, 30, 10),
                            new Availability(date, "DLX", 12, 6, 6)))
                    .toList();
        });

        AvailabilityResult result = tools.findAvailability(FROM.toString(), FROM.plusDays(13).toString(), context);

        assertThat(result.rows()).hasSize(28);
        assertThat(result.typesWithMissingDates()).isEmpty();
        assertThatThrownBy(() -> tools.findAvailability(FROM.toString(), FROM.plusDays(14).toString(), context))
                .isInstanceOf(ToolInputException.class).hasMessage("기간을 14일 이내로 줄이십시오.");
    }

    private ReservationSearchResult search(String from, String to, List<String> statuses, String source) {
        return tools.searchReservations(from, to, statuses, null, source, null, null, null, context);
    }

    private ReservationSearch captured() {
        ArgumentCaptor<ReservationSearch> captor = ArgumentCaptor.forClass(ReservationSearch.class);
        verify(salesQueryContract, atLeastOnce()).searchReservations(captor.capture());
        return captor.getValue();
    }

    private static ReservationPage page(int totalCount, ReservationItem... items) {
        return new ReservationPage(totalCount, List.of(items));
    }

    private static ReservationItem item(String reservationNo, String status, String source, long guestId,
            String type) {
        return new ReservationItem(1L, reservationNo, guestId, type, FROM, FROM.plusDays(2), status, source, 300000L);
    }

    private static ReservationView view(String reservationNo, String status, String source, long guestId,
            long roomTypeId) {
        return new ReservationView(1L, reservationNo, status, source, "OTA-" + reservationNo, guestId, "예약자",
                roomTypeId, roomTypeId, "FLEX", FROM, FROM.plusDays(2), 2, 0, "고층 부탁", LocalTime.of(15, 0),
                "FREE_CANCEL", 300000L, 0);
    }
}
